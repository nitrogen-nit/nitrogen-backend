package vn.nitrogen.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import nitrogen.testing.support.TestcontainersBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.domain.User;
import vn.nitrogen.identity.repository.KeycloakSyncRepository;
import vn.nitrogen.identity.repository.OAuthAccountRepository;
import vn.nitrogen.identity.repository.UserRepository;
import vn.nitrogen.platform.security.NitrogenAuthenticationToken;
import vn.nitrogen.platform.security.NitrogenPrincipal;

/** Quản trị tài khoản với PostgreSQL thật và một Keycloak giả có trạng thái. */
@SpringBootTest(properties = "nitrogen.keycloak-admin.sync-interval=PT1H")
@AutoConfigureMockMvc
@ActiveProfiles({"test", "web"})
@Tag("docker")
@Tag("integration")
class AdminUserIntegrationTest extends TestcontainersBase {

    private static final String ISSUER = "https://auth.example.test/realms/nitrogen";
    private static final String USERS = "/api/v1/admin/users";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNode SPEC = readSpec();
    private static final FakeKeycloak KEYCLOAK = new FakeKeycloak();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserRepository users;

    @Autowired
    private OAuthAccountRepository oauthAccounts;

    @Autowired
    private KeycloakSyncRepository syncs;

    @Autowired
    private KeycloakSyncJob job;

    private final List<Integer> openTransactions = new CopyOnWriteArrayList<>();
    private UUID admin;
    private UUID student;

    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        registry.add("nitrogen.keycloak-admin.realm-url", KEYCLOAK::url);
        registry.add("nitrogen.keycloak-admin.token-uri", () -> KEYCLOAK.url() + "/token");
        registry.add("nitrogen.keycloak-admin.client-secret", () -> "secret");
    }

    @BeforeEach
    void setUp() {
        cleanUp();
        KEYCLOAK.reset();
        admin = account("admin", "STUDENT", "ADMIN");
        student = account("student", "STUDENT");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from integration.outbox_events");
        jdbc.update("delete from administration.audit_logs");
        jdbc.update("delete from identity.oauth_accounts");
        jdbc.update("delete from identity.users");
    }

    @Test
    void lockIsAuditedPublishedAndAppliedToKeycloak() throws Exception {
        lock(student).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LOCKED"))
                .andExpect(jsonPath("$.keycloakSync").value("PENDING"));

        assertThat(jdbc.queryForMap("select actor_id, action, target_id, reason from administration.audit_logs"))
                .isEqualTo(Map.of("actor_id", admin, "action", "USER_LOCKED", "target_id", student,
                        "reason", "spam"));
        assertThat(jdbc.queryForObject("""
                select payload->>'status' || ' ' || (payload->>'previousStatus') || ' ' || (payload->>'version')
                from integration.outbox_events where event_type = 'core.UserStatusChanged'""", String.class))
                .isEqualTo("LOCKED ACTIVE " + jdbc.queryForObject(
                        "select row_version from identity.users where id = ?", Long.class, student));

        job.syncPending();

        assertThat(KEYCLOAK.writes).containsExactly("disable student", "logout student");
        assertThat(syncStatus(student)).isEqualTo("SUCCEEDED");
    }

    @Test
    void repeatedCommandsChangeNothing() throws Exception {
        lock(student).andExpect(status().isOk());
        job.syncPending();
        lock(student).andExpect(status().isOk()).andExpect(jsonPath("$.keycloakSync").value("SUCCEEDED"));
        assertRecorded(1);

        unlock(student).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        unlock(student).andExpect(status().isOk());
        assertRecorded(2);
        job.syncPending();
        assertThat(KEYCLOAK.enabled("student")).isTrue();
    }

    @Test
    void failedLockIsRetriedWithTheCurrentStatus() throws Exception {
        lock(student).andExpect(status().isOk());
        KEYCLOAK.available = false;
        job.syncPending();
        assertThat(syncStatus(student)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("select attempts from identity.keycloak_sync", Integer.class)).isEqualTo(1);

        KEYCLOAK.available = true;
        job.syncPending();
        assertThat(KEYCLOAK.writes).as("chưa tới giờ thử lại").isEmpty();

        unlock(student).andExpect(status().isOk());
        job.syncPending();
        assertThat(KEYCLOAK.writes).as("lần khoá cũ không được chạy sau khi mở").containsExactly("enable student");
        assertThat(syncStatus(student)).isEqualTo("SUCCEEDED");
    }

    @Test
    void unlockDuringTheSyncIsNotLost() throws Exception {
        lock(student).andExpect(status().isOk());
        KEYCLOAK.beforeStatusWrite = () -> {
            KEYCLOAK.beforeStatusWrite = null;
            try {
                unlock(student).andExpect(status().isOk());
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            assertThat(syncs.claim(Instant.now(), Instant.now().plusSeconds(60), 5))
                    .as("replica khác không được chạy song song cho cùng user").isEmpty();
        };

        job.syncPending();
        assertThat(syncStatus(student)).isEqualTo("PENDING");

        job.syncPending();
        assertThat(KEYCLOAK.enabled("student")).isTrue();
        assertThat(syncStatus(student)).isEqualTo("SUCCEEDED");
    }

    @Test
    void userMissingInKeycloakIsReportedAndCanBeRetried() throws Exception {
        KEYCLOAK.delete("student");
        lock(student).andExpect(status().isOk());
        job.syncPending();
        assertThat(syncStatus(student)).isEqualTo("FAILED");

        lock(student).andExpect(status().isOk()).andExpect(jsonPath("$.keycloakSync").value("PENDING"));
        assertRecorded(1);
    }

    @Test
    void administratorsCannotLockOrDemoteThemselves() throws Exception {
        lock(admin).andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("ADMIN_SELF_CHANGE"));
        call(admin, "admin", delete(USERS + "/{id}/roles/ADMIN", admin)).andExpect(status().isConflict());

        assertThat(KEYCLOAK.roles("admin")).contains("ADMIN");
        assertRecorded(0);
    }

    /** Token còn role ADMIN nhưng quyền đã bị gỡ, hoặc tài khoản đã bị khoá. */
    @Test
    void currentRoleAndStatusOfTheCallerAreChecked() throws Exception {
        KEYCLOAK.roles("admin").remove("ADMIN");
        lock(student).andExpect(status().isForbidden()).andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        KEYCLOAK.roles("admin").add("ADMIN");
        jdbc.update("update identity.users set status = 'LOCKED' where id = ?", admin);
        lock(student).andExpect(status().isForbidden());
        assertRecorded(0);
    }

    @Test
    void twoAdministratorsActingOnEachOtherLeaveOne() throws Exception {
        for (int round = 0; round < 5; round++) {
            setUp();
            UUID other = account("other", "ADMIN");
            boolean useLock = round % 2 == 0;
            List<Integer> results = together(
                    () -> remove(admin, "admin", other, useLock), () -> remove(other, "other", admin, useLock));

            assertThat(results).containsExactlyInAnyOrder(useLock ? 200 : 204, 403);
            long remaining = List.of("admin", "other").stream()
                    .filter(subject -> KEYCLOAK.roles(subject).contains("ADMIN"))
                    .filter(subject -> users.findById(subject.equals("admin") ? admin : other)
                            .orElseThrow().isActive())
                    .count();
            assertThat(remaining).isEqualTo(1);
        }
    }

    @Test
    void grantingARoleEndsOldSessionsFirstAndIsAuditedOnce() throws Exception {
        grantTeacher().andExpect(status().isNoContent());
        grantTeacher().andExpect(status().isNoContent());

        assertThat(KEYCLOAK.writes).containsExactly("logout student", "grant TEACHER student");
        assertThat(audits()).containsExactly(
                "USER_ROLE_GRANT_REQUESTED TEACHER", "USER_ROLE_GRANT_SUCCEEDED TEACHER");

        call(admin, "admin", delete(USERS + "/{id}/roles/TEACHER", student)).andExpect(status().isNoContent());
        assertThat(KEYCLOAK.roles("student")).containsExactly("STUDENT");
        assertThat(audits()).endsWith("USER_ROLE_REVOKE_REQUESTED TEACHER", "USER_ROLE_REVOKE_SUCCEEDED TEACHER").hasSize(4);
        call(admin, "admin", put(USERS + "/{id}/roles/STUDENT", student)).andExpect(status().isBadRequest());
    }

    @Test
    void inheritedRoleIsNotReportedAsRevoked() throws Exception {
        KEYCLOAK.roles("student").add("TEACHER");
        KEYCLOAK.inherited.add("TEACHER");

        call(admin, "admin", delete(USERS + "/{id}/roles/TEACHER", student)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ROLE_INHERITED"));
        assertThat(audits()).containsExactly(
                "USER_ROLE_REVOKE_REQUESTED TEACHER", "USER_ROLE_REVOKE_FAILED TEACHER");
    }

    @Test
    void lostRoleResponseIsReconciled() throws Exception {
        KEYCLOAK.loseRoleResponse = true;
        grantTeacher().andExpect(status().isNoContent());
        assertThat(audits()).containsExactly(
                "USER_ROLE_GRANT_REQUESTED TEACHER", "USER_ROLE_GRANT_SUCCEEDED TEACHER");
    }

    @Test
    void unknownRoleOutcomeIsAuditedAndRetryIsClean() throws Exception {
        KEYCLOAK.goDownOnRoleWrite = true;
        grantTeacher().andExpect(status().isServiceUnavailable());
        assertThat(audits()).containsExactly(
                "USER_ROLE_GRANT_REQUESTED TEACHER", "USER_ROLE_GRANT_UNCONFIRMED TEACHER");

        KEYCLOAK.goDownOnRoleWrite = false;
        KEYCLOAK.available = true;
        grantTeacher().andExpect(status().isNoContent());
        assertThat(audits()).hasSize(2);
    }

    /** Keycloak chậm không được chiếm connection của pool; đo ngay trong lúc nó đang xử lý request. */
    @Test
    void noTransactionIsOpenWhileCallingKeycloak() throws Exception {
        KEYCLOAK.beforeAnyReply = () -> openTransactions.add(jdbc.queryForObject("""
                select count(*) from pg_stat_activity
                where datname = current_database() and state = 'idle in transaction'""", Integer.class));

        lock(student).andExpect(status().isOk());
        grantTeacher().andExpect(status().isNoContent());
        job.syncPending();

        assertThat(openTransactions).hasSizeGreaterThan(5).containsOnly(0);
    }

    /** Replica giữ lease bị dừng giữa chừng: lease tự hết hạn, người đến sau không chờ mãi. */
    @Test
    void anotherChangeInProgressIsReportedAndAnExpiredLeaseIsTakenOver() throws Exception {
        jdbc.update("update identity.admin_lease set holder = ?, leased_until = now() + interval '1 minute'",
                UUID.randomUUID());
        lock(student).andExpect(status().isServiceUnavailable());
        assertRecorded(0);

        jdbc.update("update identity.admin_lease set leased_until = now() - interval '1 second'");
        lock(student).andExpect(status().isOk());
    }

    @Test
    void nothingChangesWhileKeycloakIsDown() throws Exception {
        KEYCLOAK.available = false;
        lock(student).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
        grantTeacher().andExpect(status().isServiceUnavailable());

        assertThat(users.findById(student).orElseThrow().isActive()).isTrue();
        assertRecorded(0);
    }

    @Test
    void searchesByTextAndStatus() throws Exception {
        account("a_b");
        lock(student).andExpect(status().isOk());

        search("query=STUDENT").andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].email").value("student@x.vn"))
                .andExpect(jsonPath("$.items[0].keycloakSync").value("PENDING"));
        search("query=_").andExpect(jsonPath("$.totalItems").value(1));
        search("query=%25").andExpect(jsonPath("$.totalItems").value(0));
        search("status=ACTIVE").andExpect(jsonPath("$.totalItems").value(2));
        search("page=1&size=2").andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items.length()").value(1));
        call(admin, "admin", get(USERS + "?size=101")).andExpect(status().isBadRequest());
    }

    @Test
    void detailShowsRolesFromKeycloak() throws Exception {
        KEYCLOAK.roles("student").add("TEACHER");
        call(admin, "admin", get(USERS + "/{id}", student)).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value(student.toString()))
                .andExpect(jsonPath("$.roles[0]").value("STUDENT"))
                .andExpect(jsonPath("$.roles[1]").value("TEACHER"));
        call(admin, "admin", get(USERS + "/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
    }

    @Test
    void reasonIsRequired() throws Exception {
        call(admin, "admin", post(USERS + "/{id}/lock", student)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());
    }

    private UUID account(String subject, String... roles) {
        User user = users.saveAndFlush(User.provisioned(subject + "@x.vn", subject, Instant.now()));
        oauthAccounts.saveAndFlush(OAuthAccount.link(user, ISSUER, "keycloak", subject, user.getEmail()));
        KEYCLOAK.add(subject, roles);
        return user.getId();
    }

    private ResultActions lock(UUID target) throws Exception {
        return changeStatus(admin, "admin", target, "lock");
    }

    private ResultActions unlock(UUID target) throws Exception {
        return changeStatus(admin, "admin", target, "unlock");
    }

    private ResultActions changeStatus(UUID actor, String subject, UUID target, String action) throws Exception {
        return call(actor, subject, post(USERS + "/{id}/" + action, target)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"spam\"}"));
    }

    private ResultActions grantTeacher() throws Exception {
        return call(admin, "admin", put(USERS + "/{id}/roles/TEACHER", student));
    }

    private int remove(UUID actor, String subject, UUID target, boolean useLock) throws Exception {
        ResultActions result = useLock
                ? changeStatus(actor, subject, target, "lock")
                : call(actor, subject, delete(USERS + "/{id}/roles/ADMIN", target));
        return result.andReturn().getResponse().getStatus();
    }

    private ResultActions search(String query) throws Exception {
        return call(admin, "admin", get(USERS + "?" + query)).andExpect(status().isOk());
    }

    private ResultActions call(UUID actor, String subject, MockHttpServletRequestBuilder request) throws Exception {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").issuer(ISSUER).subject(subject).build();
        var principal = new NitrogenPrincipal(actor, ISSUER, subject, Set.of("ADMIN"));
        ResultActions result = mockMvc.perform(request.with(authentication(new NitrogenAuthenticationToken(
                principal, jwt, AuthorityUtils.createAuthorityList("ROLE_ADMIN", "PRINCIPAL_USER")))));
        assertMatchesContract(result.andReturn());
        return result;
    }

    /** Mọi status trả ra phải được khai trong OpenAPI, và body 200 đúng các field của schema. */
    private static void assertMatchesContract(MvcResult result) throws Exception {
        String path = result.getRequest().getRequestURI().replaceFirst(USERS + "/[^/]+", USERS + "/{userId}")
                .replaceFirst("/roles/.*", "/roles/{role}");
        JsonNode operation = SPEC.get("paths").get(path).get(result.getRequest().getMethod().toLowerCase(Locale.ROOT));
        String status = String.valueOf(result.getResponse().getStatus());
        assertThat(operation.get("responses").has(status)).as("%s trả %s", operation.get("operationId"), status)
                .isTrue();
        if (status.equals("200")) {
            String schema = operation.at("/responses/200/content/application~1json/schema/$ref").asText();
            assertFields(schema, JSON.readTree(result.getResponse().getContentAsByteArray()));
        }
    }

    private static void assertFields(String ref, JsonNode body) {
        JsonNode properties = SPEC.at(ref.substring(1)).get("properties");
        assertThat(body.fieldNames()).toIterable().as(ref)
                .containsExactlyInAnyOrderElementsOf(() -> properties.fieldNames());
        if (properties.has("user")) {
            assertFields(properties.at("/user/$ref").asText(), body.get("user"));
        }
        if (properties.has("items")) {
            body.get("items").forEach(item -> assertFields(properties.at("/items/items/$ref").asText(), item));
        }
    }

    private static JsonNode readSpec() {
        try {
            return new ObjectMapper(new YAMLFactory())
                    .readTree(Path.of("../../contracts/openapi/nitrogen-api.yaml").toFile());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private interface Command {
        int run() throws Exception;
    }

    private static List<Integer> together(Command... commands) throws Exception {
        CyclicBarrier start = new CyclicBarrier(commands.length);
        List<Integer> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(commands.length)) {
            List<Future<Integer>> running = new ArrayList<>();
            for (Command command : commands) {
                running.add(pool.submit(() -> {
                    start.await();
                    return command.run();
                }));
            }
            for (Future<Integer> result : running) {
                results.add(result.get());
            }
        }
        return results;
    }

    private void assertRecorded(int changes) {
        assertThat(audits()).hasSize(changes);
        assertThat(jdbc.queryForObject("select count(*) from integration.outbox_events", Integer.class))
                .isEqualTo(changes);
    }

    private List<String> audits() {
        return jdbc.queryForList(
                "select action || ' ' || reason from administration.audit_logs order by occurred_at", String.class);
    }

    private String syncStatus(UUID userId) {
        return jdbc.queryForObject(
                "select status from identity.keycloak_sync where user_id = ?", String.class, userId);
    }
}
