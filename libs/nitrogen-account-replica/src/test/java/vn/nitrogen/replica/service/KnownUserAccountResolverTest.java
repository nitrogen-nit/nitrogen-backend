package vn.nitrogen.replica.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.oauth2.jwt.Jwt;
import vn.nitrogen.platform.security.AccountResolver.Active;
import vn.nitrogen.platform.security.AccountResolver.Inactive;
import vn.nitrogen.platform.security.AccountResolver.Resolution;
import vn.nitrogen.platform.security.AccountResolver.Unavailable;
import vn.nitrogen.platform.security.AccountResolver.Unknown;
import vn.nitrogen.replica.domain.KnownUser;

@Tag("unit")
class KnownUserAccountResolverTest {

    private static final String ISSUER = "https://auth.example.test/realms/nitrogen";
    private static final String SUBJECT = "subject-1";
    private static final UUID USER_ID = UUID.randomUUID();

    private final KnownUserService users = mock(KnownUserService.class);
    private final LearnerAccountClient learner = mock(LearnerAccountClient.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<LearnerAccountClient> learnerProvider = mock(ObjectProvider.class);
    private final KnownUserAccountResolver resolver = new KnownUserAccountResolver(
            users, learnerProvider, new ReplicaProperties(Duration.ofMinutes(4)));

    @BeforeEach
    void setUp() {
        when(learnerProvider.getIfAvailable()).thenReturn(learner);
        when(users.find(ISSUER, SUBJECT)).thenReturn(Optional.empty());
    }

    @Test
    void freshReplicaAnswersWithoutCallingLearner() {
        known("ACTIVE", Duration.ofMinutes(3));
        assertThat(resolve()).isEqualTo(new Active(USER_ID));

        known("LOCKED", Duration.ofMinutes(3));
        assertThat(resolve()).isEqualTo(new Inactive());

        verifyNoInteractions(learner);
    }

    @Test
    void everyStatusOtherThanActiveIsRejected() {
        for (String status : new String[] {"PENDING", "LOCKED", "DISABLED", "SOMETHING_NEW"}) {
            known(status, Duration.ZERO);
            assertThat(resolve()).as(status).isEqualTo(new Inactive());
        }
    }

    @Test
    void missingUserIsLookedUpAndStored() {
        KnownUser fromLearner = user("ACTIVE", Duration.ZERO);
        when(learner.lookup(ISSUER, SUBJECT)).thenReturn(Optional.of(fromLearner));
        when(users.applyAndGet(fromLearner)).thenReturn(fromLearner);

        assertThat(resolve()).isEqualTo(new Active(USER_ID));
        verify(users).applyAndGet(fromLearner);
    }

    @Test
    void newerStateStoredDuringTheLookupWins() {
        KnownUser fromLearner = user("ACTIVE", Duration.ZERO);
        when(learner.lookup(ISSUER, SUBJECT)).thenReturn(Optional.of(fromLearner));
        when(users.applyAndGet(fromLearner)).thenReturn(user("LOCKED", Duration.ZERO));

        assertThat(resolve()).isEqualTo(new Inactive());
    }

    @Test
    void userUnknownToLearnerIsUnknownAndNotStored() {
        when(learner.lookup(ISSUER, SUBJECT)).thenReturn(Optional.empty());

        assertThat(resolve()).isEqualTo(new Unknown());
        verify(users, never()).applyAndGet(any());
    }

    @Test
    void staleActiveUserIsVerifiedAgain() {
        known("ACTIVE", Duration.ofMinutes(4));
        KnownUser locked = user("LOCKED", Duration.ZERO);
        when(learner.lookup(ISSUER, SUBJECT)).thenReturn(Optional.of(locked));
        when(users.applyAndGet(locked)).thenReturn(locked);

        assertThat(resolve()).isEqualTo(new Inactive());
    }

    @Test
    void learnerFailureNeverLetsAStaleOrMissingUserThrough() {
        when(learner.lookup(ISSUER, SUBJECT)).thenThrow(new LearnerUnavailableException("down"));

        assertThat(resolve()).isEqualTo(new Unavailable());
        known("ACTIVE", Duration.ofMinutes(4));
        assertThat(resolve()).isEqualTo(new Unavailable());
        known("LOCKED", Duration.ofHours(1));
        assertThat(resolve()).isEqualTo(new Inactive());
    }

    @Test
    void missingLearnerConfigurationIsUnavailable() {
        when(learnerProvider.getIfAvailable()).thenReturn(null);

        assertThat(resolve()).isEqualTo(new Unavailable());
    }

    @Test
    void tokenWithoutIssuerOrSubjectIsUnknown() {
        Jwt.Builder token = Jwt.withTokenValue("token").header("alg", "RS256");

        assertThat(resolver.resolve(token.subject(SUBJECT).build())).isEqualTo(new Unknown());
        assertThat(resolver.resolve(token.issuer(ISSUER).subject(" ").build())).isEqualTo(new Unknown());
        verifyNoInteractions(users, learner);
    }

    @Test
    void databaseFailureIsUnavailable() {
        when(users.find(ISSUER, SUBJECT)).thenThrow(new DataAccessResourceFailureException("down"));

        assertThat(resolve()).isEqualTo(new Unavailable());
    }

    private Resolution resolve() {
        return resolver.resolve(Jwt.withTokenValue("token").header("alg", "RS256")
                .issuer(ISSUER).subject(SUBJECT).build());
    }

    private void known(String status, Duration age) {
        when(users.find(ISSUER, SUBJECT)).thenReturn(Optional.of(user(status, age)));
    }

    private static KnownUser user(String status, Duration age) {
        return new KnownUser(ISSUER, SUBJECT, USER_ID, status, 1, Instant.now().minus(age));
    }
}
