package vn.nitrogen.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Luật nghiệp vụ của các entity trong module identity.
 *
 * <p>Thuần POJO, không Spring context và không Docker: những luật ở đây không
 * cần database để kiểm chứng, nên chúng chạy trong profile {@code unit} và
 * không phụ thuộc Testcontainers.
 */
@Tag("unit")
class IdentityDomainTest {

    private static final Instant NOW = Instant.parse("2026-10-05T00:00:00Z");

    private static User newUser() {
        return User.active("learner@example.test", "Learner");
    }

    @Nested
    class UserRules {

        @Test
        void normalizesEmailOnCreation() {
            User user = User.active("  MiXeD.Case@Example.TEST  ", "Mixed Case");

            assertThat(user.getEmail()).isEqualTo("mixed.case@example.test");
        }

        @Test
        void startsActiveWithDefaultTimezoneAndNoCredentials() {
            User user = newUser();

            assertThat(user.isActive()).isTrue();
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(user.getTimezone()).isEqualTo("Asia/Ho_Chi_Minh");
            assertThat(user.getPasswordHash()).isNull();
            assertThat(user.isEmailVerified()).isFalse();
            assertThat(user.getEmailVerifiedAt()).isNull();
            assertThat(user.getLastLoginAt()).isNull();
            assertThat(user.getRowVersion()).isZero();
            assertThat(user.getDisplayName()).isEqualTo("Learner");
        }

        @Test
        void provisionedUserIsActiveVerifiedWithoutPassword() {
            User user = User.provisioned("  Student@Example.TEST ", "Student", NOW);

            assertThat(user.getEmail()).isEqualTo("student@example.test");
            assertThat(user.getDisplayName()).isEqualTo("Student");
            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(user.isEmailVerified()).isTrue();
            assertThat(user.getEmailVerifiedAt()).isEqualTo(NOW);
            assertThat(user.getPasswordHash()).isNull();
        }

        @Test
        void disableMakesUserInactive() {
            User user = newUser();

            user.disable();

            assertThat(user.isActive()).isFalse();
            assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
        }

        @Test
        void changePasswordStoresHash() {
            User user = newUser();

            user.changePassword("argon2id$hash");

            assertThat(user.getPasswordHash()).isEqualTo("argon2id$hash");
        }

        @Test
        void verifyEmailSetsFlagAndTimestampTogether() {
            User user = newUser();

            user.verifyEmail(NOW);

            assertThat(user.isEmailVerified()).isTrue();
            assertThat(user.getEmailVerifiedAt()).isEqualTo(NOW);
        }

        @Test
        void registerPendingStoresHashAndWaitsForVerification() {
            User user = User.registerPending("  New@Example.TEST ", "New", "{bcrypt}hash");

            assertThat(user.getEmail()).isEqualTo("new@example.test");
            assertThat(user.getStatus()).isEqualTo(UserStatus.PENDING);
            assertThat(user.isActive()).isFalse();
            assertThat(user.getPasswordHash()).isEqualTo("{bcrypt}hash");
            assertThat(user.isEmailVerified()).isFalse();
        }

        @Test
        void verifyEmailActivatesPendingUser() {
            User user = User.registerPending("new@example.test", "New", "{bcrypt}hash");

            user.verifyEmail(NOW);

            assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(user.getEmailVerifiedAt()).isEqualTo(NOW);
        }

        @Test
        void verifyEmailDoesNotReactivateDisabledUser() {
            User user = User.registerPending("new@example.test", "New", "{bcrypt}hash");
            user.disable();

            user.verifyEmail(NOW);

            assertThat(user.getStatus()).isEqualTo(UserStatus.DISABLED);
            assertThat(user.isEmailVerified()).isTrue();
        }

        @Test
        void recordLoginStoresLastLoginInstant() {
            User user = newUser();

            user.recordLogin(NOW);

            assertThat(user.getLastLoginAt()).isEqualTo(NOW);
        }

        @Test
        void setTimezoneOverridesDefault() {
            User user = newUser();

            user.setTimezone("UTC");

            assertThat(user.getTimezone()).isEqualTo("UTC");
        }

        @Test
        void unlockRestoresTheStateBeforeTheLock() {
            User verified = User.provisioned("a@x.vn", "A", NOW);
            User unverified = User.registerPending("b@x.vn", "B", "hash");

            for (User user : List.of(verified, unverified)) {
                user.lock();
                assertThat(user.getStatus()).isEqualTo(UserStatus.LOCKED);
                assertThat(user.isBlocked()).isTrue();
                user.unlock();
                assertThat(user.isBlocked()).isFalse();
            }

            assertThat(verified.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(unverified.getStatus()).isEqualTo(UserStatus.PENDING);
        }

        @Test
        void populatesTimestampsOnPersist() {
            User user = newUser();

            user.onCreate();

            assertThat(user.getCreatedAt()).isNotNull();
            assertThat(user.getUpdatedAt()).isEqualTo(user.getCreatedAt());
        }

        @Test
        void advancesUpdatedAtOnUpdate() {
            User user = newUser();
            user.onCreate();
            Instant createdAt = user.getCreatedAt();

            user.onUpdate();

            assertThat(user.getCreatedAt()).isEqualTo(createdAt);
            assertThat(user.getUpdatedAt()).isAfterOrEqualTo(createdAt);
        }
    }

    @Nested
    class RefreshTokenRules {

        private RefreshToken issued() {
            return RefreshToken.issue(newUser(), "refresh-hash", NOW, NOW.plusSeconds(3600));
        }

        @Test
        void carriesIssuedStateFromFactory() {
            User user = newUser();

            RefreshToken token = RefreshToken.issue(user, "refresh-hash", NOW, NOW.plusSeconds(3600));

            assertThat(token.getUser()).isSameAs(user);
            assertThat(token.getTokenHash()).isEqualTo("refresh-hash");
            assertThat(token.getIssuedAt()).isEqualTo(NOW);
            assertThat(token.getExpiresAt()).isEqualTo(NOW.plusSeconds(3600));
            assertThat(token.getRowVersion()).isZero();
        }

        @Test
        void startsNotRevoked() {
            RefreshToken token = issued();

            assertThat(token.isRevoked()).isFalse();
            assertThat(token.getRevokedAt()).isNull();
        }

        @Test
        void revokeMarksTokenWithInstant() {
            RefreshToken token = issued();

            token.revoke(NOW.plusSeconds(60));

            assertThat(token.isRevoked()).isTrue();
            assertThat(token.getRevokedAt()).isEqualTo(NOW.plusSeconds(60));
        }

        @Test
        void expiryIsIndependentOfRevocation() {
            RefreshToken token = issued();

            assertThat(token.isExpiredAt(NOW.plusSeconds(3599))).isFalse();
            assertThat(token.isExpiredAt(NOW.plusSeconds(3600))).isTrue();
            assertThat(token.isExpiredAt(NOW.plusSeconds(3601))).isTrue();
            assertThat(token.isRevoked()).isFalse();
        }
    }

    @Nested
    class PasswordResetTokenRules {

        private PasswordResetToken issued() {
            return PasswordResetToken.issue(newUser(), "reset-hash", NOW, NOW.plusSeconds(900));
        }

        @Test
        void carriesIssuedStateFromFactory() {
            User user = newUser();

            PasswordResetToken token =
                    PasswordResetToken.issue(user, "reset-hash", NOW, NOW.plusSeconds(900));

            assertThat(token.getUser()).isSameAs(user);
            assertThat(token.getTokenHash()).isEqualTo("reset-hash");
            assertThat(token.getIssuedAt()).isEqualTo(NOW);
            assertThat(token.getExpiresAt()).isEqualTo(NOW.plusSeconds(900));
            assertThat(token.getRowVersion()).isZero();
        }

        @Test
        void startsNotConsumed() {
            PasswordResetToken token = issued();

            assertThat(token.isConsumed()).isFalse();
            assertThat(token.getConsumedAt()).isNull();
        }

        @Test
        void consumeMarksTokenWithInstant() {
            PasswordResetToken token = issued();

            token.consume(NOW.plusSeconds(30));

            assertThat(token.isConsumed()).isTrue();
            assertThat(token.getConsumedAt()).isEqualTo(NOW.plusSeconds(30));
        }

        @Test
        void expiryIsIndependentOfConsumption() {
            PasswordResetToken token = issued();

            assertThat(token.isExpiredAt(NOW.plusSeconds(899))).isFalse();
            assertThat(token.isExpiredAt(NOW.plusSeconds(900))).isTrue();
            assertThat(token.isConsumed()).isFalse();
        }
    }

    @Nested
    class OAuthAccountRules {

        private static final String GOOGLE_ISSUER = "https://accounts.google.com";

        private static final String APPLE_ISSUER = "https://appleid.apple.com";

        @Test
        void carriesLinkedStateFromFactory() {
            User user = newUser();

            OAuthAccount account = OAuthAccount.link(user, GOOGLE_ISSUER, "google", "google-sub-1", user.getEmail());

            assertThat(account.getUser()).isSameAs(user);
            assertThat(account.getIssuer()).isEqualTo(GOOGLE_ISSUER);
            assertThat(account.getProvider()).isEqualTo("google");
            assertThat(account.getProviderSubject()).isEqualTo("google-sub-1");
            assertThat(account.getProviderEmail()).isEqualTo("learner@example.test");
            assertThat(account.getRowVersion()).isZero();
        }

        @Test
        void allowsMissingProviderEmail() {
            OAuthAccount account = OAuthAccount.link(newUser(), APPLE_ISSUER, "apple", "apple-sub-1", null);

            assertThat(account.getProviderEmail()).isNull();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "   ")
        void rejectsBlankIssuer(String issuer) {
            User user = newUser();

            assertThatThrownBy(() -> OAuthAccount.link(user, issuer, "google", "google-sub", null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Issuer must not be blank");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "   ")
        void rejectsBlankProvider(String provider) {
            User user = newUser();

            assertThatThrownBy(() -> OAuthAccount.link(user, GOOGLE_ISSUER, provider, "google-sub", null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Provider must not be blank");
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = "   ")
        void rejectsBlankSubject(String subject) {
            User user = newUser();

            assertThatThrownBy(() -> OAuthAccount.link(user, GOOGLE_ISSUER, "google", subject, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Subject must not be blank");
        }

        @Test
        void populatesTimestampsOnPersist() {
            OAuthAccount account =
                    OAuthAccount.link(newUser(), GOOGLE_ISSUER, "google", "google-sub-2", "learner@example.test");

            account.onCreate();

            assertThat(account.getLinkedAt()).isNotNull();
            assertThat(account.getUpdatedAt()).isEqualTo(account.getLinkedAt());
        }

        @Test
        void advancesUpdatedAtOnUpdateAndKeepsLinkedAt() {
            OAuthAccount account =
                    OAuthAccount.link(newUser(), GOOGLE_ISSUER, "google", "google-sub-3", "learner@example.test");
            account.onCreate();
            Instant linkedAt = account.getLinkedAt();

            account.onUpdate();

            assertThat(account.getLinkedAt()).isEqualTo(linkedAt);
            assertThat(account.getUpdatedAt()).isAfterOrEqualTo(linkedAt);
        }
    }

    @Nested
    class EmailVerificationTokenRules {

        @Test
        void consumeMarksTokenUsed() {
            EmailVerificationToken token = EmailVerificationToken.issue(
                    newUser(), "hash", NOW, NOW.plusSeconds(60));

            assertThat(token.isConsumed()).isFalse();
            token.consume(NOW.plusSeconds(1));

            assertThat(token.isConsumed()).isTrue();
            assertThat(token.getConsumedAt()).isEqualTo(NOW.plusSeconds(1));
        }

        @Test
        void expiresAtExpiryInstant() {
            EmailVerificationToken token = EmailVerificationToken.issue(
                    newUser(), "hash", NOW, NOW.plusSeconds(60));

            assertThat(token.isExpiredAt(NOW.plusSeconds(59))).isFalse();
            assertThat(token.isExpiredAt(NOW.plusSeconds(60))).isTrue();
        }
    }
}
