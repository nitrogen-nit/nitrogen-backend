package vn.nitrogen.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import nitrogen.testing.support.TestcontainersBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.nitrogen.identity.domain.User;

@SpringBootTest
@ActiveProfiles({"test", "core"})
@Tag("docker")
@Tag("integration")
class OAuthAccountConcurrentLinkingTest extends TestcontainersBase {

    private static final String ISSUER = "http://localhost:8180/realms/nitrogen";

    private static final String PROVIDER = "keycloak";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private enum InsertResult {
        SUCCESS,
        CONFLICT
    }

    @Test
    void shouldAllowOnlyOneMappingForConcurrentRequests() throws Exception {
        UUID firstUserId = createUser("first").getId();
        UUID secondUserId = createUser("second").getId();
        String subject = UUID.randomUUID().toString();
        CountDownLatch readyLatch = new CountDownLatch(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<InsertResult> firstFuture =
                    executor.submit(() -> linkAccount(firstUserId, subject, readyLatch, startLatch));
            Future<InsertResult> secondFuture =
                    executor.submit(() -> linkAccount(secondUserId, subject, readyLatch, startLatch));

            assertThat(readyLatch.await(15, TimeUnit.SECONDS))
                    .as("Both workers should be ready")
                    .isTrue();
            startLatch.countDown();
            List<InsertResult> results = List.of(
                    firstFuture.get(30, TimeUnit.SECONDS),
                    secondFuture.get(30, TimeUnit.SECONDS));

            assertThat(results).containsExactlyInAnyOrder(InsertResult.SUCCESS, InsertResult.CONFLICT);
            Long mappingCount = jdbcTemplate.queryForObject(
                    """
                    SELECT COUNT(*)
                    FROM identity.oauth_accounts
                    WHERE issuer = ?
                      AND provider_subject = ?
                    """,
                    Long.class,
                    ISSUER,
                    subject);
            assertThat(mappingCount).isEqualTo(1L);
            UUID mappedUserId = jdbcTemplate.queryForObject(
                    """
                    SELECT user_id
                    FROM identity.oauth_accounts
                    WHERE issuer = ?
                      AND provider_subject = ?
                    """,
                    UUID.class,
                    ISSUER,
                    subject);
            assertThat(mappedUserId).isIn(firstUserId, secondUserId);
            assertThat(userRepository.existsById(firstUserId)).isTrue();
            assertThat(userRepository.existsById(secondUserId)).isTrue();
        } finally {
            startLatch.countDown();
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private InsertResult linkAccount(
            UUID userId,
            String subject,
            CountDownLatch readyLatch,
            CountDownLatch startLatch) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try {
            return transaction.execute(status -> {
                readyLatch.countDown();
                awaitStart(startLatch);
                jdbcTemplate.update(
                        """
                        INSERT INTO identity.oauth_accounts (id, user_id, issuer, provider, provider_subject)
                        VALUES (?, ?, ?, ?, ?)
                        """,
                        UUID.randomUUID(),
                        userId,
                        ISSUER,
                        PROVIDER,
                        subject);
                return InsertResult.SUCCESS;
            });
        } catch (DataIntegrityViolationException exception) {
            return InsertResult.CONFLICT;
        }
    }

    private static void awaitStart(CountDownLatch startLatch) {
        try {
            if (!startLatch.await(15, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for start signal");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Worker interrupted", exception);
        }
    }

    private User createUser(String prefix) {
        return userRepository.saveAndFlush(User.active(
                "%s-%s@example.test".formatted(prefix, UUID.randomUUID()),
                "Concurrent Test User"));
    }
}
