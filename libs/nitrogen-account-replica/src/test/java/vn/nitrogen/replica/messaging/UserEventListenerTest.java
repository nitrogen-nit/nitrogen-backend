package vn.nitrogen.replica.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.rabbitmq.client.Channel;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.AmqpIOException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import tools.jackson.databind.json.JsonMapper;
import vn.nitrogen.platform.messaging.InvalidMessageEnvelopeException;
import vn.nitrogen.platform.messaging.MessageEnvelope;
import vn.nitrogen.platform.messaging.MessagingTopology;
import vn.nitrogen.platform.messaging.RabbitIdempotentConsumer;
import vn.nitrogen.replica.service.KnownUserService;

/** Quyết định thử lại hay bỏ, và các payload sai contract. Đường đi thật nằm ở integration test. */
@Tag("unit")
class UserEventListenerTest {

    private static final String SERVICE = "authoring";
    private static final long DELIVERY_TAG = 7;
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final String VALID = """
            {"userId":"0198f000-0000-7000-8000-000000000001","issuer":"i","subject":"s",
             "status":"ACTIVE","version":0,"addedLater":true}
            """;

    private final RabbitIdempotentConsumer consumer = mock(RabbitIdempotentConsumer.class);
    private final MessageConverter converter = mock(MessageConverter.class);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final Channel channel = mock(Channel.class);
    private final UserEventListener listener =
            new UserEventListener(consumer, mock(KnownUserService.class), converter, rabbit, SERVICE);

    @BeforeEach
    void setUp() {
        when(converter.fromMessage(any())).thenReturn(envelope("core.UserProvisioned", 1, VALID));
    }

    @Test
    void retriesUntilTheLimitThenDeadLetters() throws Exception {
        when(consumer.processAndAcknowledge(anyString(), any(), any(), anyLong(), any()))
                .thenThrow(new IllegalStateException("down"));

        listener.onMessage(message(UserEventListener.MAX_RETRIES - 1), channel);
        verify(channel).basicReject(DELIVERY_TAG, false);
        verifyNoInteractions(rabbit);

        Message exhausted = message(UserEventListener.MAX_RETRIES);
        listener.onMessage(exhausted, channel);
        verify(rabbit).send(MessagingTopology.DEAD_LETTER_EXCHANGE, "core.user.provisioned", exhausted);
        assertThat(exhausted.getMessageProperties().getHeaders())
                .containsEntry(UserEventListener.FAILED_CONSUMER_HEADER, "authoring.known-users");
        verify(channel).basicAck(DELIVERY_TAG, false);
    }

    @Test
    void messageIsNotAcknowledgedWhenItCannotBeDeadLettered() throws Exception {
        when(converter.fromMessage(any())).thenReturn("not an envelope");
        doThrow(new AmqpIOException(new java.io.IOException("broker down")))
                .when(rabbit).send(anyString(), anyString(), any(Message.class));

        assertThatThrownBy(() -> listener.onMessage(message(0), channel)).isInstanceOf(AmqpIOException.class);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        verify(consumer, never()).processAndAcknowledge(anyString(), any(), eq(channel), anyLong(), any());
    }

    @Test
    void unknownFieldsAreIgnoredAndFutureClockIsCapped() {
        MessageEnvelope early = new MessageEnvelope(UUID.randomUUID(), "core.UserProvisioned", 1,
                UUID.randomUUID(), null, "User", UUID.randomUUID(), Instant.now().plusSeconds(3600),
                MAPPER.readTree(VALID));

        assertThat(UserEventParser.parse(early).verifiedAt()).isBeforeOrEqualTo(Instant.now());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"version\":-1}",
            "{\"version\":1.5}",
            "{\"version\":\"1\"}",
            "{\"version\":1,\"issuer\":\" \"}",
            "{\"version\":1,\"issuer\":\"i\",\"subject\":3}",
            "{\"version\":1,\"issuer\":\"i\",\"subject\":\"s\"}",
            "{\"version\":1,\"issuer\":\"i\",\"subject\":\"s\",\"userId\":\"nope\"}",
            "{\"version\":1,\"issuer\":\"i\",\"subject\":\"s\",\"userId\":\"0198f000-0000-7000-8000-000000000001\"}"
    })
    void rejectsPayloadsThatBreakTheContract(String payload) {
        MessageEnvelope envelope = envelope("core.UserStatusChanged", 1, payload);

        assertThatThrownBy(() -> UserEventParser.parse(envelope))
                .isInstanceOf(InvalidMessageEnvelopeException.class);
    }

    @Test
    void rejectsOtherMessageTypesAndVersions() {
        MessageEnvelope otherType = envelope("identity.UserRegistered", 1, VALID);
        MessageEnvelope otherVersion = envelope("core.UserProvisioned", 2, VALID);

        assertThatThrownBy(() -> UserEventParser.parse(otherType))
                .isInstanceOf(InvalidMessageEnvelopeException.class);
        assertThatThrownBy(() -> UserEventParser.parse(otherVersion))
                .isInstanceOf(InvalidMessageEnvelopeException.class);
    }

    private static MessageEnvelope envelope(String type, int version, String payload) {
        return new MessageEnvelope(UUID.randomUUID(), type, version, UUID.randomUUID(), null, "User",
                UUID.randomUUID(), Instant.parse("2026-12-24T00:00:00Z"), MAPPER.readTree(payload));
    }

    /** {@code x-death} như broker ghi: một dòng cho queue này, một dòng cho retry queue. */
    private static Message message(long rejections) {
        MessageProperties properties = new MessageProperties();
        properties.setDeliveryTag(DELIVERY_TAG);
        // Bản quay lại từ retry queue mang tên queue; key gốc nằm trong x-death.
        properties.setReceivedRoutingKey(ReplicaTopologyConfig.queueName(SERVICE));
        properties.setHeader("x-death", List.of(
                Map.of("queue", ReplicaTopologyConfig.retryQueueName(SERVICE), "reason", "expired", "count", 99L),
                Map.of("queue", ReplicaTopologyConfig.queueName(SERVICE), "reason", "rejected", "count", rejections,
                        "routing-keys", List.of("core.user.provisioned"))));
        return new Message(new byte[0], properties);
    }
}
