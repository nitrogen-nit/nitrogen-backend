package nitrogen.testing.support;

import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** {@link AbstractEndpointAuthorizationTest} cho service nhận tài khoản từ bản sao {@code replica.known_users}. */
public abstract class AbstractReplicaEndpointAuthorizationTest extends AbstractEndpointAuthorizationTest {

    /** Trả lời "không có tài khoản" cho token chưa có hồ sơ; không có learner thì service trả 503. */
    private static final FakeLearner LEARNER = new FakeLearner();

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void learner(DynamicPropertyRegistry registry) {
        registry.add("nitrogen.learner.base-url", LEARNER::baseUrl);
        registry.add("nitrogen.learner.token-uri", () -> LEARNER.baseUrl() + "/token");
        registry.add("nitrogen.learner.client-id", () -> "replica-client");
        registry.add("nitrogen.learner.client-secret", () -> "secret");
    }

    @Override
    protected void givenActiveAccount(String issuer, String subject, String token) {
        AbstractAccountReplicaTest.insertKnownUser(jdbc, issuer, subject, UUID.randomUUID(), Duration.ZERO);
    }
}
