package nitrogen.testing.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import nitrogen.testing.support.TestTokenIssuer.Key;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Bản sao tài khoản trong một service thật: event qua RabbitMQ, learner và JWKS qua HTTP, rồi
 * request có access token.
 *
 * <p>Mỗi service nhúng thư viện replica kế thừa lớp này, để chứng minh queue, database, resolver và
 * service client của chính nó đã nối đúng. Quy tắc chi tiết được kiểm trong thư viện.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"nitrogen.service.worker-port=0", "nitrogen.replica.backfill.enabled=true"})
@ActiveProfiles({"test", "web", "worker"})
@Import(WhoAmIController.class)
@Tag("docker")
@Tag("integration")
public abstract class AbstractAccountReplicaTest extends TestcontainersBase {

    private static final String LISTED_SUBJECT = UUID.randomUUID().toString();
    private static final UUID LISTED_USER = UUID.randomUUID();
    private static final TestTokenIssuer ISSUER = new TestTokenIssuer();
    private static final FakeLearner LEARNER = new FakeLearner();
    private static final Key KEY = Key.generate();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private final String subject = UUID.randomUUID().toString();
    private final UUID userId = UUID.randomUUID();

    @LocalServerPort
    private int port;

    @Autowired
    private RabbitTemplate rabbit;

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void dependencies(DynamicPropertyRegistry registry) {
        ISSUER.publish(KEY);
        LEARNER.listed(TestTokenIssuer.ISSUER, LISTED_SUBJECT, LISTED_USER);
        registry.add("nitrogen.security.jwt.issuer-uri", () -> TestTokenIssuer.ISSUER);
        registry.add("nitrogen.security.jwt.jwk-set-uri", ISSUER::jwkSetUri);
        registry.add("nitrogen.security.jwt.audience", () -> "nitrogen-api");
        registry.add("nitrogen.security.jwt.user-clients", () -> "nitrogen-web");
        registry.add("nitrogen.learner.base-url", LEARNER::baseUrl);
        registry.add("nitrogen.learner.token-uri", () -> LEARNER.baseUrl() + "/token");
        registry.add("nitrogen.learner.client-id", () -> "replica-client");
        registry.add("nitrogen.learner.client-secret", () -> "secret");
    }

    /** Tên trong {@code nitrogen.service.name}. */
    protected abstract String serviceName();

    @BeforeEach
    void learnerIsUp() {
        LEARNER.available(true);
    }

    @Test
    void provisionedUserIsKnownByTheNitrogenIdWithoutCallingLearner() throws Exception {
        publish("core.UserProvisioned", "ACTIVE", 0, UUID.randomUUID());
        waitUntil(() -> "ACTIVE".equals(status()));

        HttpResponse<String> response = call();
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(userId.toString()).isNotEqualTo(subject);
        assertThat(LEARNER.lookups(subject)).isZero();
    }

    @Test
    void lockWinsOverDuplicatesAndLateOlderEvents() throws Exception {
        publish("core.UserProvisioned", "ACTIVE", 0, UUID.randomUUID());
        waitUntil(() -> "ACTIVE".equals(status()));
        assertThat(call().statusCode()).isEqualTo(200);

        UUID lock = UUID.randomUUID();
        UUID late = UUID.randomUUID();
        publish("core.UserStatusChanged", "LOCKED", 1, lock);
        waitUntil(() -> "LOCKED".equals(status()));
        publish("core.UserStatusChanged", "LOCKED", 1, lock);
        publish("core.UserProvisioned", "ACTIVE", 0, late);
        waitUntil(() -> processed(late) == 1);

        assertThat(status()).isEqualTo("LOCKED");
        assertThat(processed(lock)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from replica.known_users where subject = ?",
                Integer.class, subject)).isEqualTo(1);
        assertThat(call().statusCode()).isEqualTo(401);
    }

    /** Event khoá bị mất hoặc worker dừng: trạng thái quá hạn không được dùng để cho qua. */
    @Test
    void staleActiveStateIsNeverTrusted() throws Exception {
        insertKnownUser(jdbc, TestTokenIssuer.ISSUER, subject, userId, Duration.ofMinutes(5));

        LEARNER.available(false);
        assertThat(call().statusCode()).isEqualTo(503);

        LEARNER.available(true);
        LEARNER.account(TestTokenIssuer.ISSUER, subject, userId, "LOCKED", 1);
        assertThat(call().statusCode()).isEqualTo(401);
        assertThat(status()).isEqualTo("LOCKED");
    }

    @Test
    void missingUserIsLookedUpOnceAndUnknownUserIsRejected() throws Exception {
        // sub là UUID hợp lệ: chỉ bị từ chối nếu service không lấy sub làm user id.
        assertThat(call().statusCode()).isEqualTo(401);
        assertThat(status()).isNull();

        LEARNER.account(TestTokenIssuer.ISSUER, subject, userId, "ACTIVE", 0);
        assertThat(call().body()).isEqualTo(userId.toString());
        assertThat(call().statusCode()).isEqualTo(200);
        assertThat(LEARNER.lookups(subject)).isEqualTo(2);
        assertThat(LEARNER.tokenClient()).isEqualTo("Basic " + Base64.getEncoder()
                .encodeToString("replica-client:secret".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void startupBackfillCopiesAccounts() throws Exception {
        waitUntil(() -> !jdbc.queryForList("select 1 from replica.known_users where subject = ? and user_id = ?",
                LISTED_SUBJECT, LISTED_USER).isEmpty());
    }

    @Test
    void replicaIsKeyedByIdentityAndHasNoForeignKeys() {
        assertThat(jdbc.queryForList("""
                select pg_get_constraintdef(oid) from pg_constraint
                where conrelid = 'replica.known_users'::regclass and contype in ('p', 'f')
                """, String.class)).containsExactly("PRIMARY KEY (issuer, subject)");
    }

    /** Ghi thẳng một tài khoản ACTIVE đã được xác nhận cách đây {@code age}. */
    public static void insertKnownUser(
            JdbcTemplate jdbc, String issuer, String subject, UUID userId, Duration age) {
        jdbc.update("""
                insert into replica.known_users
                    (issuer, subject, user_id, status, source_version, verified_at, updated_at)
                values (?, ?, ?, 'ACTIVE', 0, now() - make_interval(secs => ?), now())
                """, issuer, subject, userId, (double) age.toSeconds());
    }

    private void publish(String type, String status, long version, UUID messageId) {
        String body = """
                {"messageId":"%s","messageType":"%s","schemaVersion":1,"correlationId":"%s","causationId":null,
                 "aggregateType":"User","aggregateId":"%s","occurredAt":"%s",
                 "payload":{"userId":"%s","issuer":"%s","subject":"%s","status":"%s","version":%d}}
                """.formatted(messageId, type, UUID.randomUUID(), userId, Instant.now(),
                userId, TestTokenIssuer.ISSUER, subject, status, version);
        String routingKey = type.equals("core.UserProvisioned")
                ? "core.user.provisioned" : "core.user.status-changed";
        rabbit.send("nitrogen.events.v1", routingKey, MessageBuilder
                .withBody(body.getBytes(StandardCharsets.UTF_8))
                .setContentType("application/json")
                .setHeader("__TypeId__", "vn.nitrogen.platform.messaging.MessageEnvelope")
                .build());
    }

    private String status() {
        return jdbc.queryForList("select status from replica.known_users where subject = ?", String.class, subject)
                .stream().findFirst().orElse(null);
    }

    private int processed(UUID messageId) {
        return jdbc.queryForObject("""
                select count(*) from integration.processed_messages where consumer_name = ? and message_id = ?
                """, Integer.class, serviceName() + ".known-users", messageId);
    }

    private HttpResponse<String> call() throws Exception {
        String token = KEY.sign(Map.of(
                "iss", TestTokenIssuer.ISSUER, "sub", subject, "aud", List.of("nitrogen-api"),
                "azp", "nitrogen-web", "typ", "Bearer", "nitrogen_principal_type", "user",
                "exp", Instant.now().plusSeconds(300).getEpochSecond()));
        return HTTP.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + WhoAmIController.PATH))
                .header("Authorization", "Bearer " + token).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(20);
        while (!condition.getAsBoolean()) {
            assertThat(Instant.now()).as("timed out").isBefore(deadline);
            Thread.sleep(50);
        }
    }
}
