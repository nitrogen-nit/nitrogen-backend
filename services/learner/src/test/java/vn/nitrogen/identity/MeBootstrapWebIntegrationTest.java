package vn.nitrogen.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import nitrogen.testing.support.TestcontainersBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.nitrogen.identity.dto.MeResponse;
import vn.nitrogen.identity.repository.UserRepository;
import vn.nitrogen.identity.service.ProfileBootstrapService;
import vn.nitrogen.integration.api.OutboxApi;
import vn.nitrogen.platform.observability.CorrelationId;
import vn.nitrogen.platform.security.NitrogenAuthenticationToken;
import vn.nitrogen.platform.security.NitrogenPrincipal;
import vn.nitrogen.platform.security.NitrogenUnprovisionedPrincipal;
import vn.nitrogen.platform.security.NitrogenUnprovisionedToken;
import vn.nitrogen.platform.security.access.AuthenticatedEndpoint;

/**
 * Tạo hồ sơ lần đầu qua {@code GET /api/v1/me}, với PostgreSQL thật.
 *
 * <p>Không đặt {@code @Transactional}: các luồng phải commit thật thì mới va chạm unique.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "web"})
@Import(MeBootstrapWebIntegrationTest.UserOnlyController.class)
@Tag("docker")
@Tag("integration")
class MeBootstrapWebIntegrationTest extends TestcontainersBase {

    private static final String ISSUER = "http://localhost:8180/realms/nitrogen";
    private static final String USER_ONLY_PATH = "/api/v1/test/user-only";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ProfileBootstrapService profiles;

    @MockitoSpyBean
    private OutboxApi outbox;

    @MockitoSpyBean
    private UserRepository users;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Learner chưa có endpoint nào dùng {@code @AuthenticatedEndpoint}; controller này chỉ có trong test. */
    @RestController
    static class UserOnlyController {

        @AuthenticatedEndpoint
        @GetMapping(USER_ONLY_PATH)
        String userOnly() {
            return "ok";
        }
    }

    /** Dọn cả trước mỗi test: container dùng chung, test class khác có thể để lại dữ liệu. */
    @BeforeEach
    @AfterEach
    void cleanUp() {
        jdbc.update("delete from integration.outbox_events");
        jdbc.update("delete from identity.oauth_accounts");
        jdbc.update("delete from identity.users");
    }

    @Test
    void firstCallCreatesProfile() throws Exception {
        mockMvc.perform(get("/api/v1/me").with(unprovisioned(jwt(newSubject(), "a@x.vn", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("a@x.vn"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.roles[0]").value("STUDENT"));

        assertProfileRows(1);
    }

    @Test
    void provisionedEventMatchesSchema() throws Exception {
        String subject = newSubject();
        MeResponse me = profiles.bootstrap(jwt(subject, "a@x.vn", true));

        JsonNode payload = objectMapper.readTree(jdbc.queryForObject(
                "select payload::text from integration.outbox_events where event_type = 'core.UserProvisioned'",
                String.class));

        assertThat(validate("core.user-provisioned.v1.json", payload)).isEmpty();
        assertThat(payload.has("email")).isFalse();
        assertThat(payload.get("userId").asText()).isEqualTo(me.id().toString());
        assertThat(payload.get("subject").asText()).isEqualTo(subject);
        assertThat(payload.get("version").asLong())
                .as("version phải là row_version đã commit")
                .isEqualTo(jdbc.queryForObject("select row_version from identity.users", Long.class));
    }

    @Test
    void outboxRowCarriesRequestCorrelationIdAndContractMetadata() throws Exception {
        UUID correlationId = UUID.randomUUID();
        mockMvc.perform(get("/api/v1/me")
                        .header(CorrelationId.HEADER_NAME, correlationId.toString())
                        .with(unprovisioned(jwt(newSubject(), "a@x.vn", true))))
                .andExpect(status().isOk());

        Map<String, Object> event = jdbc.queryForMap("""
                select id, routing_key, schema_version, correlation_id, aggregate_id
                from integration.outbox_events""");
        assertThat(event.get("id")).isNotNull();
        assertThat(event.get("routing_key")).isEqualTo("core.user.provisioned");
        assertThat(((Number) event.get("schema_version")).intValue()).isEqualTo(1);
        assertThat(event.get("correlation_id")).isEqualTo(correlationId);
        assertThat(event.get("aggregate_id"))
                .isEqualTo(jdbc.queryForObject("select id from identity.users", UUID.class));
    }

    /** Request kia commit đúng giữa lần tìm hồ sơ đầu và lần kiểm email: phải nhận hồ sơ, không phải 409. */
    @Test
    void profileCommittedBetweenLookupAndEmailCheckIsReturned() {
        Jwt token = jwt(newSubject(), "race@x.vn", true);
        AtomicReference<UUID> winner = new AtomicReference<>();
        doAnswer(invocation -> {
            if (winner.get() == null) {
                winner.set(UUID.randomUUID());
                winner.set(CompletableFuture.supplyAsync(() -> profiles.bootstrap(token).id())
                        .get(30, TimeUnit.SECONDS));
            }
            return jdbc.queryForObject(
                    "select count(*) > 0 from identity.users where lower(email) = lower(?)",
                    Boolean.class, invocation.<String>getArgument(0));
        }).when(users).existsByEmailIgnoreCase(anyString());

        assertThat(profiles.bootstrap(token).id()).isEqualTo(winner.get());
        assertProfileRows(1);
    }

    @Test
    void displayNameLongerThanColumnIsTruncated() {
        Jwt token = Jwt.withTokenValue("test").header("alg", "none")
                .issuer(ISSUER).subject(newSubject())
                .claim("email", "a@x.vn").claim("email_verified", true)
                .claim("name", "x".repeat(300))
                .build();

        assertThat(profiles.bootstrap(token).displayName()).hasSize(255);
    }

    @Test
    void repeatedCallsDoNotDuplicate() {
        Jwt token = jwt(newSubject(), "a@x.vn", true);

        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            ids.add(profiles.bootstrap(token).id());
        }

        assertThat(ids).hasSize(1);
        assertProfileRows(1);
    }

    @Test
    void concurrentCallsCreateOneProfile() throws Exception {
        Jwt token = jwt(newSubject(), "race@x.vn", true);
        int threads = 5;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MeResponse>> results = new ArrayList<>();
        Set<UUID> ids = new HashSet<>();
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return profiles.bootstrap(token);
                }));
            }
            start.countDown();
            for (Future<MeResponse> result : results) {
                ids.add(result.get(30, TimeUnit.SECONDS).id());
            }
        } finally {
            // Chờ mọi luồng dừng hẳn để không ghi dữ liệu sau khi cleanUp đã chạy.
            pool.shutdown();
            assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(ids).hasSize(1);
        assertProfileRows(1);
    }

    @Test
    void unverifiedEmailReturns403() throws Exception {
        mockMvc.perform(get("/api/v1/me").with(unprovisioned(jwt(newSubject(), "a@x.vn", false))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("EMAIL_NOT_VERIFIED"));

        assertProfileRows(0);
    }

    @Test
    void emailOfExistingAccountReturns409() throws Exception {
        profiles.bootstrap(jwt("other-sub", "A@X.vn", true));

        mockMvc.perform(get("/api/v1/me").with(unprovisioned(jwt(newSubject(), "a@x.vn", true))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_LINK_REQUIRED"));

        assertProfileRows(1);
    }

    @Test
    void failureRollsBackEverything() {
        Jwt token = jwt(newSubject(), "a@x.vn", true);
        doThrow(new RuntimeException("boom")).when(outbox).append(any());

        assertThatThrownBy(() -> profiles.bootstrap(token)).hasMessage("boom");

        assertProfileRows(0);
    }

    @Test
    void unprovisionedUserCannotCallOtherEndpoints() throws Exception {
        Jwt token = jwt(newSubject(), "a@x.vn", true);

        mockMvc.perform(get(USER_ONLY_PATH).with(unprovisioned(token)))
                .andExpect(status().isForbidden());
        // Đối chứng: 403 ở trên là do loại principal, không phải do đường dẫn.
        mockMvc.perform(get(USER_ONLY_PATH).with(provisioned(UUID.randomUUID(), token)))
                .andExpect(status().isOk());
    }

    @Test
    void existingUserGetsProfileWithUserPrincipal() throws Exception {
        Jwt token = jwt(newSubject(), "a@x.vn", true);
        UUID id = profiles.bootstrap(token).id();

        mockMvc.perform(get("/api/v1/me").with(provisioned(id, token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));

        assertProfileRows(1);
    }

    private void assertProfileRows(int expected) {
        assertThat(count("identity.users")).as("identity.users").isEqualTo(expected);
        assertThat(count("identity.oauth_accounts")).as("identity.oauth_accounts").isEqualTo(expected);
        assertThat(count("integration.outbox_events")).as("integration.outbox_events").isEqualTo(expected);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private static String newSubject() {
        return UUID.randomUUID().toString();
    }

    private static Jwt jwt(String subject, String email, boolean verified) {
        return Jwt.withTokenValue("test")
                .header("alg", "none")
                .issuer(ISSUER)
                .subject(subject)
                .claim("email", email)
                .claim("email_verified", verified)
                .claim("name", "Học Sinh")
                .claim("realm_access", Map.of("roles", List.of("STUDENT", "offline_access")))
                .build();
    }

    private static RequestPostProcessor unprovisioned(Jwt jwt) {
        return authentication(new NitrogenUnprovisionedToken(
                new NitrogenUnprovisionedPrincipal(ISSUER, jwt.getSubject()),
                jwt,
                List.of(new SimpleGrantedAuthority(NitrogenUnprovisionedToken.AUTHORITY))));
    }

    private static RequestPostProcessor provisioned(UUID id, Jwt jwt) {
        return authentication(new NitrogenAuthenticationToken(
                new NitrogenPrincipal(id, ISSUER, jwt.getSubject(), Set.of("STUDENT")),
                jwt,
                List.of(new SimpleGrantedAuthority("PRINCIPAL_USER"))));
    }

    private Set<ValidationMessage> validate(String schemaFile, JsonNode payload) throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/json-schema/messages/" + schemaFile)) {
            assertThat(in).as("json-schema/messages/%s phải có trên classpath", schemaFile).isNotNull();
            JsonSchema schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(in);
            return schema.validate(payload);
        }
    }
}
