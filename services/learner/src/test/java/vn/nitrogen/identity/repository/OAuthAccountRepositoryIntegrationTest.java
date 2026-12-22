package vn.nitrogen.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import nitrogen.testing.support.TestcontainersBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.domain.User;

@SpringBootTest
@ActiveProfiles({"test", "core"})
@Tag("docker")
@Tag("integration")
class OAuthAccountRepositoryIntegrationTest extends TestcontainersBase {

    private static final String KEYCLOAK_ISSUER = "http://localhost:8180/realms/nitrogen";

    private static final String ANOTHER_ISSUER = "https://identity.example.com/realms/nitrogen";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private OAuthAccountRepository oauthAccountRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldFindAccountByIssuerAndSubject() {
        User user = createUser("student");
        String subject = UUID.randomUUID().toString();
        OAuthAccount account = OAuthAccount.link(user, KEYCLOAK_ISSUER, "keycloak", subject, user.getEmail());
        oauthAccountRepository.saveAndFlush(account);

        OAuthAccount found = oauthAccountRepository
                .findWithUserByIssuerAndProviderSubject(KEYCLOAK_ISSUER, subject)
                .orElseThrow();

        assertThat(found.getId()).isEqualTo(account.getId());
        assertThat(found.getIssuer()).isEqualTo(KEYCLOAK_ISSUER);
        assertThat(found.getProviderSubject()).isEqualTo(subject);
        assertThat(found.getUser().getId()).isEqualTo(user.getId());
    }

    @Test
    void shouldRejectDuplicateIssuerAndSubject() {
        User firstUser = createUser("first");
        User secondUser = createUser("second");
        String subject = UUID.randomUUID().toString();
        oauthAccountRepository.saveAndFlush(
                OAuthAccount.link(firstUser, KEYCLOAK_ISSUER, "keycloak", subject, firstUser.getEmail()));
        OAuthAccount duplicateAccount =
                OAuthAccount.link(secondUser, KEYCLOAK_ISSUER, "keycloak", subject, secondUser.getEmail());

        assertThatThrownBy(() -> oauthAccountRepository.saveAndFlush(duplicateAccount))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldAllowSameSubjectFromDifferentIssuers() {
        User firstUser = createUser("issuer-a");
        User secondUser = createUser("issuer-b");
        String subject = UUID.randomUUID().toString();

        oauthAccountRepository.saveAndFlush(
                OAuthAccount.link(firstUser, KEYCLOAK_ISSUER, "keycloak", subject, firstUser.getEmail()));
        oauthAccountRepository.saveAndFlush(
                OAuthAccount.link(secondUser, ANOTHER_ISSUER, "another-idp", subject, secondUser.getEmail()));

        OAuthAccount foundFirst = oauthAccountRepository
                .findWithUserByIssuerAndProviderSubject(KEYCLOAK_ISSUER, subject)
                .orElseThrow();
        OAuthAccount foundSecond = oauthAccountRepository
                .findWithUserByIssuerAndProviderSubject(ANOTHER_ISSUER, subject)
                .orElseThrow();
        assertThat(foundFirst.getUser().getId()).isEqualTo(firstUser.getId());
        assertThat(foundSecond.getUser().getId()).isEqualTo(secondUser.getId());
        assertThat(foundFirst.getUser().getId()).isNotEqualTo(foundSecond.getUser().getId());
    }

    @Test
    void shouldPreserveExistingUserId() {
        User user = createUser("stable");
        UUID originalUserId = user.getId();
        OAuthAccount account = OAuthAccount.link(
                user,
                KEYCLOAK_ISSUER,
                "keycloak",
                UUID.randomUUID().toString(),
                user.getEmail());

        oauthAccountRepository.saveAndFlush(account);

        User reloadedUser = userRepository.findById(originalUserId).orElseThrow();
        assertThat(reloadedUser.getId()).isEqualTo(originalUserId);
        assertThat(account.getUser().getId()).isEqualTo(originalUserId);
        Long mappingCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM identity.oauth_accounts
                WHERE user_id = ?
                """,
                Long.class,
                originalUserId);
        assertThat(mappingCount).isEqualTo(1L);
    }

    @Test
    void shouldRejectInvalidUserReference() {
        UUID nonexistentUserId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        String subject = UUID.randomUUID().toString();

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO identity.oauth_accounts (id, user_id, issuer, provider, provider_subject)
                VALUES (?, ?, ?, ?, ?)
                """,
                accountId,
                nonexistentUserId,
                KEYCLOAK_ISSUER,
                "keycloak",
                subject))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldRejectNullIssuer() {
        User user = createUser("null-issuer");

        assertThatThrownBy(() ->
                jdbcTemplate.update(
                        """
                        INSERT INTO identity.oauth_accounts (
                            id,
                            user_id,
                            issuer,
                            provider,
                            provider_subject
                        )
                        VALUES (?, ?, NULL, ?, ?)
                        """,
                        UUID.randomUUID(),
                        user.getId(),
                        "keycloak",
                        UUID.randomUUID().toString()
                )
        ).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldRejectBlankIssuer() {
        User user = createUser("blank");
        UUID accountId = UUID.randomUUID();
        String subject = UUID.randomUUID().toString();

        assertThatThrownBy(() -> jdbcTemplate.update(
                """
                INSERT INTO identity.oauth_accounts (id, user_id, issuer, provider, provider_subject)
                VALUES (?, ?, ?, ?, ?)
                """,
                accountId,
                user.getId(),
                "   ",
                "keycloak",
                subject))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private User createUser(String prefix) {
        return userRepository.saveAndFlush(User.active(uniqueEmail(prefix), "Integration Test User"));
    }

    private static String uniqueEmail(String prefix) {
        return "%s-%s@example.test".formatted(prefix, UUID.randomUUID());
    }
}
