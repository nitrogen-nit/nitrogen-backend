package vn.nitrogen.replica.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import nitrogen.testing.support.TestcontainersBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import vn.nitrogen.platform.messaging.MessageEnvelope;
import vn.nitrogen.platform.messaging.MessagingTopology;
import vn.nitrogen.replica.domain.KnownUser;
import vn.nitrogen.replica.service.KnownUserService;

/** Event thật qua RabbitMQ tới {@code replica.known_users}. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"nitrogen.service.worker-port=0", "NITROGEN_WORKER_PORT=0"})
@ActiveProfiles({"test", "worker"})
@Tag("docker")
@Tag("integration")
class UserEventListenerIntegrationTest extends TestcontainersBase {

    private static final Path FIXTURES = Path.of("../../contracts/fixtures/messages");
    private static final String PROVISIONED = "core.user-provisioned.v1.json";
    private static final String STATUS_CHANGED = "core.user-status-changed.v1.json";
    private static final String CONSUMER = ReplicaTopologyConfig.consumerName("replica-test");
    private static final String QUEUE = ReplicaTopologyConfig.queueName("replica-test");
    private static final String RETRY_QUEUE = ReplicaTopologyConfig.retryQueueName("replica-test");
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoSpyBean
    private KnownUserService users;

    @BeforeEach
    void cleanUp() {
        jdbc.update("DELETE FROM replica.known_users");
        jdbc.update("DELETE FROM integration.processed_messages");
        rabbitAdmin.purgeQueue(MessagingTopology.DEAD_LETTER_QUEUE, false);
        rabbitAdmin.purgeQueue(RETRY_QUEUE, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {PROVISIONED, STATUS_CHANGED})
    void fixturePayloadMatchesItsSchema(String name) throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        try (InputStream schema = getClass().getResourceAsStream("/json-schema/messages/" + name)) {
            assertThat(JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(schema)
                    .validate(mapper.readTree(FIXTURES.resolve(name).toFile()).get("payload"))).isEmpty();
        }
    }

    @Test
    void appliesEventsAndRecordsThemAsProcessed() throws Exception {
        MessageEnvelope provisioned = fixture(PROVISIONED);
        MessageEnvelope locked = fixture(STATUS_CHANGED);

        publish(ReplicaTopologyConfig.USER_PROVISIONED, provisioned);
        waitUntilProcessed(provisioned);
        assertThat(stored(provisioned).isActive()).isTrue();

        publish(ReplicaTopologyConfig.USER_STATUS_CHANGED, locked);
        waitUntilProcessed(locked);
        KnownUser user = stored(locked);
        assertThat(user.status()).isEqualTo("LOCKED");
        assertThat(user.sourceVersion()).isEqualTo(1);
        assertThat(user.userId()).hasToString(locked.payload().get("userId").stringValue());
        // Hạn tính từ lúc event xảy ra, không phải lúc event tới.
        assertThat(user.verifiedAt()).isEqualTo(earlier(locked.occurredAt(), Instant.now()));
    }

    @Test
    void lateOlderEventDoesNotOverwriteTheLock() throws Exception {
        MessageEnvelope locked = fixture(STATUS_CHANGED);
        MessageEnvelope provisioned = fixture(PROVISIONED);

        publish(ReplicaTopologyConfig.USER_STATUS_CHANGED, locked);
        waitUntilProcessed(locked);
        publish(ReplicaTopologyConfig.USER_PROVISIONED, provisioned);
        waitUntilProcessed(provisioned);

        assertThat(stored(locked).status()).isEqualTo("LOCKED");
        assertThat(stored(locked).sourceVersion()).isEqualTo(1);
    }

    @Test
    void redeliveredMessageIsHandledOnce() throws Exception {
        MessageEnvelope provisioned = fixture(PROVISIONED);
        MessageEnvelope marker = withNewId(provisioned);

        publish(ReplicaTopologyConfig.USER_PROVISIONED, provisioned);
        waitUntilProcessed(provisioned);
        publish(ReplicaTopologyConfig.USER_PROVISIONED, provisioned);
        publish(ReplicaTopologyConfig.USER_PROVISIONED, marker);
        waitUntilProcessed(marker);
        waitUntil(() -> depth(QUEUE) == 0);

        // Hai message id khác nhau ⇒ handler chạy hai lần, bản giao lại không chạy.
        verify(users, times(2)).apply(any());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM replica.known_users", Integer.class)).isEqualTo(1);
    }

    @Test
    void invalidMessagesGoStraightToTheDeadLetterQueue() throws Exception {
        MessageEnvelope valid = fixture(PROVISIONED);
        ObjectNode broken = ((ObjectNode) valid.payload().deepCopy()).put("version", "one");
        MessageEnvelope invalid = new MessageEnvelope(UUID.randomUUID(), valid.messageType(), 1,
                valid.correlationId(), null, valid.aggregateType(), valid.aggregateId(), valid.occurredAt(), broken);

        publish(ReplicaTopologyConfig.USER_PROVISIONED, invalid);
        assertThat(rabbit.receive(MessagingTopology.DEAD_LETTER_QUEUE, 10_000)).isNotNull();

        rabbit.send(MessagingTopology.EVENT_EXCHANGE, ReplicaTopologyConfig.USER_PROVISIONED,
                MessageBuilder.withBody("not json".getBytes()).setContentType("application/json").build());
        assertThat(rabbit.receive(MessagingTopology.DEAD_LETTER_QUEUE, 10_000)).isNotNull();

        assertThat(processed(invalid)).isFalse();
        assertThat(depth(RETRY_QUEUE)).isZero();
    }

    @Test
    void failedUpdateRollsBackTheMarkerAndWaitsForRetry() throws Exception {
        MessageEnvelope provisioned = fixture(PROVISIONED);
        doThrow(new DataAccessResourceFailureException("down")).when(users).apply(any());

        publish(ReplicaTopologyConfig.USER_PROVISIONED, provisioned);

        Message waiting = rabbit.receive(RETRY_QUEUE, 10_000);
        assertThat(waiting).isNotNull();
        assertThat(waiting.getMessageProperties().getHeaders()).containsKey("x-death");
        assertThat(processed(provisioned)).isFalse();
    }

    /** Một service lỗi không được làm service khác nhận lại event. */
    @Test
    void retryComesBackOnlyToTheQueueThatFailed() throws Exception {
        String otherService = "other-service.known-users.v1";
        rabbitAdmin.declareQueue(new Queue(otherService));
        rabbitAdmin.declareBinding(new Binding(otherService, Binding.DestinationType.QUEUE,
                MessagingTopology.EVENT_EXCHANGE, "core.user.#", null));
        MessageEnvelope provisioned = fixture(PROVISIONED);
        doThrow(new DataAccessResourceFailureException("down")).doCallRealMethod().when(users).apply(any());

        publish(ReplicaTopologyConfig.USER_PROVISIONED, provisioned);
        waitUntil(() -> processed(provisioned), Duration.ofSeconds(45));

        assertThat(stored(provisioned).isActive()).isTrue();
        verify(users, times(2)).apply(any());
        assertThat(rabbit.receive(otherService, 1_000)).isNotNull();
        assertThat(rabbit.receive(otherService, 1_000)).isNull();
        rabbitAdmin.deleteQueue(otherService);
    }

    /** Projection ghi xong nhưng transaction hỏng: cả projection lẫn dấu đã xử lý đều phải mất. */
    @Test
    void failureAfterTheProjectionWasWrittenRollsBothBack() throws Exception {
        MessageEnvelope provisioned = fixture(PROVISIONED);
        doAnswer(call -> {
            call.callRealMethod();
            throw new DataAccessResourceFailureException("down");
        }).when(users).apply(any());

        publish(ReplicaTopologyConfig.USER_PROVISIONED, provisioned);

        assertThat(rabbit.receive(RETRY_QUEUE, 10_000)).isNotNull();
        assertThat(processed(provisioned)).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM replica.known_users", Integer.class)).isZero();
    }

    private void publish(String routingKey, MessageEnvelope envelope) {
        rabbit.convertAndSend(MessagingTopology.EVENT_EXCHANGE, routingKey, envelope);
    }

    private KnownUser stored(MessageEnvelope envelope) {
        return users.find(envelope.payload().get("issuer").stringValue(),
                envelope.payload().get("subject").stringValue()).orElseThrow();
    }

    private void waitUntilProcessed(MessageEnvelope envelope) throws InterruptedException {
        waitUntil(() -> processed(envelope));
    }

    private boolean processed(MessageEnvelope envelope) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM integration.processed_messages
                WHERE consumer_name = ? AND message_id = ?
                """, Integer.class, CONSUMER, envelope.messageId()) == 1;
    }

    private long depth(String queue) {
        return rabbitAdmin.getQueueInfo(queue).getMessageCount();
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        waitUntil(condition, Duration.ofSeconds(10));
    }

    private static void waitUntil(BooleanSupplier condition, Duration timeout) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (!condition.getAsBoolean()) {
            assertThat(Instant.now()).as("timed out").isBefore(deadline);
            Thread.sleep(50);
        }
    }

    private static MessageEnvelope withNewId(MessageEnvelope envelope) {
        return new MessageEnvelope(UUID.randomUUID(), envelope.messageType(), envelope.schemaVersion(),
                envelope.correlationId(), null, envelope.aggregateType(), envelope.aggregateId(),
                envelope.occurredAt(), envelope.payload());
    }

    private static Instant earlier(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }

    private static MessageEnvelope fixture(String name) throws Exception {
        return MAPPER.readValue(Files.readString(FIXTURES.resolve(name)), MessageEnvelope.class);
    }
}
