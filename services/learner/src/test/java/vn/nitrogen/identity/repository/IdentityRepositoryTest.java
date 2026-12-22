package vn.nitrogen.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.domain.PasswordResetToken;
import vn.nitrogen.identity.domain.RefreshToken;
import vn.nitrogen.identity.domain.User;
import nitrogen.testing.support.TestcontainersBase;

@SpringBootTest
@ActiveProfiles({"test", "core"})
@Tag("docker")
class IdentityRepositoryTest extends TestcontainersBase {

    private static final String GOOGLE_ISSUER = "https://accounts.google.com";

    @Autowired
    private UserRepository users;

    @Autowired
    private OAuthAccountRepository oauthAccounts;

    @Autowired
    private RefreshTokenRepository refreshTokens;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokens;

    @Test
    void findsUserByEmailIgnoringCase() {
        User user = users.saveAndFlush(User.active(uniqueEmail("email"), "Email User"));

        assertThat(users.findByEmailIgnoreCase(user.getEmail().toUpperCase()))
                .isPresent()
                .get()
                .extracting(User::getId)
                .isEqualTo(user.getId());
    }

    @Test
    void rejectsDuplicateEmailWithDifferentCase() {
        String email = uniqueEmail("duplicate");
        users.saveAndFlush(User.active(email, "First User"));

        assertThatThrownBy(() -> users.saveAndFlush(User.active(email.toUpperCase(), "Second User")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsOAuthAccountByProviderAndSubject() {
        User user = users.saveAndFlush(User.active(uniqueEmail("oauth"), "OAuth User"));
        OAuthAccount account = OAuthAccount.link(
                user,
                GOOGLE_ISSUER,
                "google",
                "google-sub-%s".formatted(UUID.randomUUID()),
                user.getEmail());
        oauthAccounts.saveAndFlush(account);

        assertThat(oauthAccounts.findByProviderAndProviderSubject(
                account.getProvider(),
                account.getProviderSubject())).isPresent();
    }

    @Test
    void rejectsDuplicateOAuthProviderSubject() {
        User firstUser = users.saveAndFlush(User.active(uniqueEmail("oauth-first"), "First OAuth User"));
        User secondUser = users.saveAndFlush(User.active(uniqueEmail("oauth-second"), "Second OAuth User"));
        String providerSubject = "duplicate-sub-%s".formatted(UUID.randomUUID());
        oauthAccounts.saveAndFlush(
                OAuthAccount.link(firstUser, GOOGLE_ISSUER, "google", providerSubject, firstUser.getEmail()));

        assertThatThrownBy(() -> oauthAccounts.saveAndFlush(
                OAuthAccount.link(secondUser, GOOGLE_ISSUER, "google", providerSubject, secondUser.getEmail())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsOnlyActiveRefreshToken() {
        User user = users.saveAndFlush(User.active(uniqueEmail("refresh"), "Refresh User"));
        Instant now = Instant.parse("2026-10-05T00:00:00Z");
        RefreshToken token = refreshTokens.saveAndFlush(RefreshToken.issue(
                user,
                "refresh-hash-%s".formatted(UUID.randomUUID()),
                now.minusSeconds(60),
                now.plusSeconds(3600)));

        assertThat(refreshTokens.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(
                token.getTokenHash(),
                now)).isPresent();

        token.revoke(now);
        refreshTokens.saveAndFlush(token);

        assertThat(refreshTokens.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(
                token.getTokenHash(),
                now)).isEmpty();
    }

    @Test
    void rejectsDuplicateRefreshTokenHash() {
        User user = users.saveAndFlush(User.active(uniqueEmail("refresh-duplicate"), "Refresh Duplicate User"));
        Instant now = Instant.parse("2026-10-05T00:00:00Z");
        String tokenHash = "refresh-duplicate-%s".formatted(UUID.randomUUID());
        refreshTokens.saveAndFlush(RefreshToken.issue(
                user,
                tokenHash,
                now.minusSeconds(60),
                now.plusSeconds(3600)));

        assertThatThrownBy(() -> refreshTokens.saveAndFlush(RefreshToken.issue(
                user,
                tokenHash,
                now.minusSeconds(30),
                now.plusSeconds(7200))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsOnlyUsablePasswordResetToken() {
        User user = users.saveAndFlush(User.active(uniqueEmail("reset"), "Reset User"));
        Instant now = Instant.parse("2026-10-05T00:00:00Z");
        PasswordResetToken token = passwordResetTokens.saveAndFlush(PasswordResetToken.issue(
                user,
                "reset-hash-%s".formatted(UUID.randomUUID()),
                now.minusSeconds(60),
                now.plusSeconds(900)));

        assertThat(passwordResetTokens.findByTokenHashAndConsumedAtIsNullAndExpiresAtAfter(
                token.getTokenHash(),
                now)).isPresent();

        token.consume(now);
        passwordResetTokens.saveAndFlush(token);

        assertThat(passwordResetTokens.findByTokenHashAndConsumedAtIsNullAndExpiresAtAfter(
                token.getTokenHash(),
                now)).isEmpty();
    }

    @Test
    void rejectsDuplicatePasswordResetTokenHash() {
        User user = users.saveAndFlush(User.active(uniqueEmail("reset-duplicate"), "Reset Duplicate User"));
        Instant now = Instant.parse("2026-10-05T00:00:00Z");
        String tokenHash = "reset-duplicate-%s".formatted(UUID.randomUUID());
        passwordResetTokens.saveAndFlush(PasswordResetToken.issue(
                user,
                tokenHash,
                now.minusSeconds(60),
                now.plusSeconds(900)));

        assertThatThrownBy(() -> passwordResetTokens.saveAndFlush(PasswordResetToken.issue(
                user,
                tokenHash,
                now.minusSeconds(30),
                now.plusSeconds(1200))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldAllowSameSubjectFromDifferentIssuers() {
        User firstUser = users.saveAndFlush(User.active(uniqueEmail("issuer-one"), "Issuer One User"));
        User secondUser = users.saveAndFlush(User.active(uniqueEmail("issuer-two"), "Issuer Two User"));
        String subject = UUID.randomUUID().toString();
        String firstIssuer = "https://auth.example.com/realms/one";
        String secondIssuer = "https://auth.example.com/realms/two";

        oauthAccounts.saveAndFlush(
                OAuthAccount.link(firstUser, firstIssuer, "keycloak", subject, firstUser.getEmail()));
        oauthAccounts.saveAndFlush(
                OAuthAccount.link(secondUser, secondIssuer, "keycloak", subject, secondUser.getEmail()));

        assertThat(oauthAccounts.findWithUserByIssuerAndProviderSubject(firstIssuer, subject))
                .isPresent()
                .get()
                .extracting(account -> account.getUser().getId())
                .isEqualTo(firstUser.getId());
        assertThat(oauthAccounts.findWithUserByIssuerAndProviderSubject(secondIssuer, subject))
                .isPresent()
                .get()
                .extracting(account -> account.getUser().getId())
                .isEqualTo(secondUser.getId());
    }

    private static String uniqueEmail(String prefix) {
        return "%s-%s@example.test".formatted(prefix, UUID.randomUUID());
    }
}
