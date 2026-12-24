package vn.nitrogen.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.jayway.jsonpath.JsonPath;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import nitrogen.testing.support.TestcontainersBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.CannotCreateTransactionException;
import vn.nitrogen.identity.repository.OAuthAccountRepository;
import vn.nitrogen.identity.repository.UserRepository;
import vn.nitrogen.platform.observability.CorrelationId;

/**
 * {@code GET /api/v1/me} với header {@code Authorization: Bearer}, đi qua converter và
 * {@code LearnerAccountResolver} thật. Chỉ thay {@link JwtDecoder}: chữ ký và claim chuẩn đã
 * được kiểm ở {@code OidcResourceServerTest}. Mọi response đều được đối chiếu với
 * {@code contracts/openapi/nitrogen-api.yaml}.
 */
@SpringBootTest(properties = {
        "nitrogen.security.jwt.issuer-uri=" + MeAccessTokenWebIntegrationTest.ISSUER,
        "nitrogen.security.jwt.jwk-set-uri=" + MeAccessTokenWebIntegrationTest.ISSUER + "/certs",
        "nitrogen.security.jwt.audience=nitrogen-api",
        "nitrogen.security.jwt.user-clients=nitrogen-web",
        "nitrogen.security.jwt.service-clients=delivery-service"
})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "web"})
@Tag("docker")
@Tag("integration")
class MeAccessTokenWebIntegrationTest extends TestcontainersBase {

    static final String ISSUER = "https://auth.example.test/realms/nitrogen";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNode SPEC = readSpec();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoSpyBean
    private OAuthAccountRepository oauthAccounts;

    @MockitoSpyBean
    private UserRepository users;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        jdbc.update("delete from integration.outbox_events");
        jdbc.update("delete from identity.oauth_accounts");
        jdbc.update("delete from identity.users");
    }

    @Test
    void firstLoginCreatesProfileAndNextCallReturnsIt() throws Exception {
        Jwt token = userToken().build();

        String first = me(token).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        me(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(JsonPath.<String>read(first, "$.id")));
        assertThat(count("identity.users")).isEqualTo(1);
        assertThat(count("integration.outbox_events")).isEqualTo(1);
    }

    /** Role đổi ở Keycloak có hiệu lực ngay ở token kế tiếp, không phụ thuộc bảng user_roles. */
    @Test
    void rolesAlwaysComeFromTheToken() throws Exception {
        String subject = UUID.randomUUID().toString();
        for (List<String> roles : List.of(List.of("STUDENT"), List.of("STUDENT", "TEACHER"), List.of("ADMIN"))) {
            Jwt token = userToken().subject(subject).claim("realm_access", Map.of("roles", roles)).build();
            String body = me(token).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(JsonPath.<List<String>>read(body, "$.roles")).containsExactlyInAnyOrderElementsOf(roles);
        }
        assertThat(count("identity.user_roles")).isZero();
    }

    @Test
    void lockedAccountIsRejected() throws Exception {
        Jwt token = userToken().build();
        me(token).andExpect(status().isOk());
        jdbc.update("update identity.users set status = 'LOCKED'");

        me(token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    void responseExposesOnlyPublishedFields() throws Exception {
        String body = me(userToken().build()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        Set<String> published = new TreeSet<>();
        SPEC.at("/components/schemas/MeResponse/properties").fieldNames().forEachRemaining(published::add);
        Set<String> actual = new TreeSet<>();
        JSON.readTree(body).fieldNames().forEachRemaining(actual::add);
        assertThat(actual).isEqualTo(published);
        assertThat(JsonPath.<String>read(body, "$.id"))
                .isEqualTo(jdbc.queryForObject("select id::text from identity.users", String.class));
    }

    @Test
    void invalidTokenIsUnauthorized() throws Exception {
        when(jwtDecoder.decode("test-token")).thenThrow(new BadJwtException("secret decoder detail"));

        perform().andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"))
                .andExpect(content().string(not(containsString("secret decoder detail"))));
    }

    @Test
    void emailOfAnotherAccountIsConflict() throws Exception {
        me(userToken().build()).andExpect(status().isOk());

        me(userToken().build())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_LINK_REQUIRED"));
    }

    @Test
    void accountLookupFailureIsServiceUnavailable() throws Exception {
        doThrow(new CannotCreateTransactionException("db down")).when(oauthAccounts)
                .findWithUserByIssuerAndProviderSubject(anyString(), anyString());

        me(userToken().build())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
    }

    @Test
    void databaseFailureWhileCreatingProfileIsServiceUnavailable() throws Exception {
        doThrow(new DataAccessResourceFailureException("db down")).when(users).existsByEmailIgnoreCase(anyString());

        me(userToken().build())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
    }

    @Test
    void unexpectedErrorHidesDetailAndKeepsCorrelationId() throws Exception {
        doThrow(new IllegalStateException("table identity.users")).when(users).existsByEmailIgnoreCase(anyString());
        when(jwtDecoder.decode("test-token")).thenReturn(userToken().build());

        String correlationId = UUID.randomUUID().toString();
        checked(mockMvc.perform(get("/api/v1/me")
                        .header("Authorization", "Bearer test-token")
                        .header(CorrelationId.HEADER_NAME, correlationId)))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string(CorrelationId.HEADER_NAME, correlationId))
                .andExpect(jsonPath("$.errorCode").value("INTERNAL_ERROR"))
                .andExpect(content().string(not(containsString("identity.users"))));
        assertThat(count("identity.users")).isZero();
    }

    @Test
    void tokenWithoutSubjectIsRejected() throws Exception {
        me(userToken().claims(claims -> claims.remove("sub")).build())
                .andExpect(status().isUnauthorized());

        assertThat(count("identity.users")).isZero();
    }

    @Test
    void missingEmailVerifiedClaimIsRejected() throws Exception {
        me(userToken().claims(claims -> claims.remove("email_verified")).build())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("EMAIL_NOT_VERIFIED"));

        assertThat(count("identity.users")).isZero();
    }

    @Test
    void serviceTokenCannotBootstrapProfile() throws Exception {
        me(userToken()
                .audience(List.of("nitrogen-learner-internal"))
                .claim("azp", "delivery-service")
                .claim("nitrogen_principal_type", "service")
                .build())
                .andExpect(status().isForbidden());

        assertThat(count("identity.users")).isZero();
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        checked(mockMvc.perform(get("/api/v1/me")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
    }

    private ResultActions me(Jwt jwt) throws Exception {
        when(jwtDecoder.decode("test-token")).thenReturn(jwt);
        return perform();
    }

    private ResultActions perform() throws Exception {
        return checked(mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer test-token")));
    }

    /** Status phải được khai báo cho GET /api/v1/me, body khớp schema, và luôn có correlation id. */
    private static ResultActions checked(ResultActions result) throws Exception {
        MockHttpServletResponse response = result.andReturn().getResponse();
        assertThat(response.getHeader(CorrelationId.HEADER_NAME)).isNotBlank();

        JsonNode declared = SPEC.at("/paths/~1api~1v1~1me/get/responses").path(String.valueOf(response.getStatus()));
        assertThat(declared.isMissingNode())
                .as("OpenAPI chưa khai báo status %s cho GET /api/v1/me", response.getStatus())
                .isFalse();
        if (declared.has("$ref")) {
            declared = SPEC.at(declared.get("$ref").asText().substring(1));
        }
        String mediaType = MediaType.parseMediaType(response.getContentType()).getType()
                + "/" + MediaType.parseMediaType(response.getContentType()).getSubtype();
        JsonNode schema = declared.path("content").path(mediaType).path("schema");
        assertThat(schema.isMissingNode()).as("OpenAPI chưa khai báo %s", mediaType).isFalse();

        ObjectNode document = schema.deepCopy();
        document.set("components", SPEC.get("components"));
        assertThat(JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(document)
                .validate(JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8)))).isEmpty();
        return result;
    }

    private static JsonNode readSpec() {
        try {
            return new ObjectMapper(new YAMLFactory())
                    .readTree(Path.of("../../contracts/openapi/nitrogen-api.yaml").toFile());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private static Jwt.Builder userToken() {
        return Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .issuer(ISSUER)
                .subject(UUID.randomUUID().toString())
                .audience(List.of("nitrogen-api"))
                .claim("azp", "nitrogen-web")
                .claim("nitrogen_principal_type", "user")
                .claim("email", "student@x.vn")
                .claim("email_verified", true)
                .claim("name", "Học Sinh");
    }
}
