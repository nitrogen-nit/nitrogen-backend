package vn.nitrogen.replica;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import nitrogen.testing.support.TestcontainersBase;
import nitrogen.testing.support.WhoAmIController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.nitrogen.replica.domain.KnownUser;
import vn.nitrogen.replica.service.KnownUserBackfill;
import vn.nitrogen.replica.service.KnownUserService;
import vn.nitrogen.replica.service.LearnerAccountClient;
import vn.nitrogen.replica.service.LearnerUnavailableException;

/** Quy tắc version trên PostgreSQL thật, và tác động của nó lên request có bearer token. */
@SpringBootTest(properties = {
        "nitrogen.security.jwt.issuer-uri=" + KnownUserReplicaIntegrationTest.ISSUER,
        "nitrogen.security.jwt.jwk-set-uri=" + KnownUserReplicaIntegrationTest.ISSUER + "/certs",
        "nitrogen.security.jwt.audience=nitrogen-api",
        "nitrogen.security.jwt.user-clients=nitrogen-web"
})
@AutoConfigureMockMvc
@Import(WhoAmIController.class)
@ActiveProfiles({"test", "web"})
@Tag("docker")
@Tag("integration")
class KnownUserReplicaIntegrationTest extends TestcontainersBase {

    static final String ISSUER = "https://auth.example.test/realms/nitrogen";
    private static final String SUBJECT = "5b1c9f0e-6a0b-4c55-9d0c-2f3f0f7f9a11";
    private static final UUID USER_ID = UUID.fromString("0198f000-0000-7000-8000-000000000001");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private KnownUserService users;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private LearnerAccountClient learner;

    @BeforeEach
    void cleanUp() {
        jdbc.update("DELETE FROM replica.known_users");
        when(jwtDecoder.decode("test-token")).thenReturn(Jwt.withTokenValue("test-token")
                .header("alg", "RS256").issuer(ISSUER).subject(SUBJECT).audience(List.of("nitrogen-api"))
                .claim("azp", "nitrogen-web").claim("nitrogen_principal_type", "user").build());
        when(learner.lookup(any(), any())).thenThrow(new LearnerUnavailableException("not expected"));
    }

    @Test
    void olderVersionNeverOverwritesNewerOne() {
        Instant now = Instant.now();
        assertThat(users.apply(user("LOCKED", 5, now.minusSeconds(60)))).isTrue();

        // Kể cả khi bản cũ được đọc sau: snapshot backfill chậm hơn event.
        assertThat(users.apply(user("ACTIVE", 4, now))).isFalse();

        assertThat(stored().status()).isEqualTo("LOCKED");
        assertThat(stored().sourceVersion()).isEqualTo(5);
    }

    @Test
    void sameVersionOnlyExtendsTheVerifiedTime() {
        Instant now = Instant.now();
        users.apply(user("ACTIVE", 1, now.minusSeconds(60)));

        assertThat(users.apply(user("ACTIVE", 1, now.minusSeconds(60)))).isFalse();
        assertThat(users.apply(user("ACTIVE", 1, now.minusSeconds(90)))).isFalse();
        assertThat(users.apply(user("ACTIVE", 1, now))).isTrue();
        assertThat(stored().verifiedAt()).isAfter(now.minusSeconds(1));
    }

    @Test
    void concurrentWritersConvergeOnTheHighestVersion() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(8)) {
            for (int i = 0; i < 40; i++) {
                int version = i;
                executor.submit(() -> {
                    start.await();
                    return users.apply(user(version == 39 ? "LOCKED" : "ACTIVE", version, Instant.now()));
                });
            }
            start.countDown();
        }

        assertThat(stored().sourceVersion()).isEqualTo(39);
        assertThat(stored().status()).isEqualTo("LOCKED");
    }

    @Test
    void backfillCanRunAgainAndDoesNotUndoANewerEvent() {
        KnownUser second = new KnownUser(ISSUER, "subject-2", UUID.randomUUID(), "ACTIVE", 0, Instant.now());
        UUID cursor = UUID.randomUUID();
        LearnerAccountClient source = mock(LearnerAccountClient.class);
        when(source.page(any(), anyInt())).thenAnswer(call -> call.getArgument(0) == null
                ? new LearnerAccountClient.Page(List.of(user("ACTIVE", 1, Instant.now())), cursor)
                : new LearnerAccountClient.Page(List.of(second), null));
        KnownUserBackfill backfill = new KnownUserBackfill(source, users, Duration.ofHours(6));

        assertThat(backfill.run()).isEqualTo(2);
        users.apply(user("LOCKED", 2, Instant.now()));
        assertThat(backfill.run()).isEqualTo(2);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM replica.known_users", Integer.class)).isEqualTo(2);
        assertThat(stored().status()).isEqualTo("LOCKED");
    }

    @Test
    void interruptedBackfillKeepsFinishedPagesAndCanBeRepeated() {
        LearnerAccountClient source = mock(LearnerAccountClient.class);
        UUID cursor = UUID.randomUUID();
        when(source.page(any(), anyInt()))
                .thenReturn(new LearnerAccountClient.Page(List.of(user("ACTIVE", 1, Instant.now())), cursor))
                .thenThrow(new LearnerUnavailableException("down"))
                .thenReturn(new LearnerAccountClient.Page(List.of(user("ACTIVE", 1, Instant.now())), null));
        KnownUserBackfill backfill = new KnownUserBackfill(source, users, Duration.ofHours(6));

        assertThatThrownBy(backfill::run).isInstanceOf(LearnerUnavailableException.class);
        assertThat(stored().status()).isEqualTo("ACTIVE");
        assertThat(backfill.run()).isEqualTo(1);
    }

    @Test
    void requestUsesTheNitrogenUserIdAndDoesNotCallLearner() throws Exception {
        users.apply(user("ACTIVE", 1, Instant.now()));

        callApi().andExpect(status().isOk()).andExpect(content().string(USER_ID.toString()));
        callApi().andExpect(status().isOk());

        verify(learner, never()).lookup(any(), any());
    }

    @Test
    void lockedUserIsRejected() throws Exception {
        users.apply(user("ACTIVE", 1, Instant.now()));
        callApi().andExpect(status().isOk());
        users.apply(user("LOCKED", 2, Instant.now()));

        callApi().andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
    }

    @Test
    void lockIsEnforcedWithinFiveMinutesEvenWhenItsEventIsLost() throws Exception {
        // Khoá xảy ra ngay sau lần xác nhận cuối, event không bao giờ tới; giờ là phút thứ 5.
        users.apply(user("ACTIVE", 1, Instant.now().minus(Duration.ofMinutes(5))));
        doReturn(Optional.of(user("LOCKED", 2, Instant.now())))
                .when(learner).lookup(ISSUER, SUBJECT);

        callApi().andExpect(status().isUnauthorized());
        assertThat(stored().status()).isEqualTo("LOCKED");
    }

    @Test
    void unknownUserIsLookedUpOnceThenServedLocally() throws Exception {
        doReturn(Optional.of(user("ACTIVE", 1, Instant.now())))
                .when(learner).lookup(ISSUER, SUBJECT);

        callApi().andExpect(status().isOk());
        callApi().andExpect(status().isOk());

        verify(learner).lookup(ISSUER, SUBJECT);
    }

    @Test
    void userWithoutACopyGets503WhenLearnerIsDown() throws Exception {
        callApi().andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
    }

    private ResultActions callApi() throws Exception {
        return mockMvc.perform(get(WhoAmIController.PATH).header("Authorization", "Bearer test-token"));
    }

    private KnownUser stored() {
        return users.find(ISSUER, SUBJECT).orElseThrow();
    }

    private static KnownUser user(String status, long version, Instant verifiedAt) {
        return new KnownUser(ISSUER, SUBJECT, USER_ID, status, version, verifiedAt);
    }
}
