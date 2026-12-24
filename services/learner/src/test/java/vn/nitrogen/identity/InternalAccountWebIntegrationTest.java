package vn.nitrogen.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import nitrogen.testing.support.TestcontainersBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.domain.User;
import vn.nitrogen.identity.repository.OAuthAccountRepository;
import vn.nitrogen.identity.repository.UserRepository;

/** API nội bộ {@code /internal/v1/accounts}, gọi bằng bearer token qua converter thật. */
@SpringBootTest(properties = {
        "nitrogen.security.jwt.issuer-uri=" + InternalAccountWebIntegrationTest.ISSUER,
        "nitrogen.security.jwt.jwk-set-uri=" + InternalAccountWebIntegrationTest.ISSUER + "/certs",
        "nitrogen.security.jwt.audience=nitrogen-api",
        "nitrogen.security.jwt.user-clients=nitrogen-web",
        "nitrogen.security.jwt.service-clients=delivery-service"
})
@AutoConfigureMockMvc
@ActiveProfiles({"test", "web"})
@Tag("docker")
@Tag("integration")
class InternalAccountWebIntegrationTest extends TestcontainersBase {

    static final String ISSUER = "https://auth.example.test/realms/nitrogen";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserRepository users;

    @Autowired
    private OAuthAccountRepository oauthAccounts;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        jdbc.update("delete from identity.oauth_accounts");
        jdbc.update("delete from identity.users");
    }

    @Test
    void lookupReturnsCurrentStateWithoutEmail() throws Exception {
        User user = account("subject-0");
        user.disable();
        user = users.saveAndFlush(user);
        serviceToken("accounts:read");

        lookup("subject-0")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.userId").value(user.getId().toString()))
                .andExpect(jsonPath("$.issuer").value(ISSUER))
                .andExpect(jsonPath("$.subject").value("subject-0"))
                .andExpect(jsonPath("$.status").value("DISABLED"))
                .andExpect(jsonPath("$.version").value(user.getRowVersion()));
        assertThat(user.getRowVersion()).isPositive();
    }

    @Test
    void unlinkedIdentityIsReportedWithItsOwnErrorCode() throws Exception {
        serviceToken("accounts:read");

        lookup("nobody").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("ACCOUNT_NOT_FOUND"));
    }

    @Test
    void pagesCoverEveryAccountOnce() throws Exception {
        for (int i = 0; i < 5; i++) {
            account("subject-" + i);
        }
        serviceToken("accounts:read");

        List<String> subjects = new ArrayList<>();
        String cursor = null;
        do {
            var request = get("/internal/v1/accounts").param("limit", "2")
                    .header("Authorization", "Bearer test-token");
            if (cursor != null) {
                request.param("after", cursor);
            }
            String body = mockMvc.perform(request).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            subjects.addAll(JsonPath.<List<String>>read(body, "$.items[*].subject"));
            cursor = JsonPath.read(body, "$.nextCursor");
        } while (cursor != null);

        assertThat(subjects).containsExactlyInAnyOrder(
                "subject-0", "subject-1", "subject-2", "subject-3", "subject-4");
    }

    @Test
    void onlyServicesWithTheScopeMayRead() throws Exception {
        account("subject-0");

        serviceToken("other");
        lookup("subject-0").andExpect(status().isForbidden());

        when(jwtDecoder.decode("test-token")).thenReturn(token().subject("subject-0")
                .audience(List.of("nitrogen-api")).claim("azp", "nitrogen-web")
                .claim("nitrogen_principal_type", "user").claim("scope", "accounts:read")
                .claim("roles", List.of("ADMIN")).build());
        lookup("subject-0").andExpect(status().isForbidden());

        mockMvc.perform(get("/internal/v1/accounts")).andExpect(status().isUnauthorized());
    }

    private User account(String subject) {
        User user = users.saveAndFlush(User.provisioned(subject + "@x.vn", subject, Instant.now()));
        oauthAccounts.saveAndFlush(OAuthAccount.link(user, ISSUER, "keycloak", subject, null));
        return user;
    }

    private ResultActions lookup(String subject) throws Exception {
        return mockMvc.perform(get("/internal/v1/accounts/lookup")
                .param("issuer", ISSUER).param("subject", subject)
                .header("Authorization", "Bearer test-token"));
    }

    private void serviceToken(String scope) {
        when(jwtDecoder.decode("test-token")).thenReturn(token().subject("service-account")
                .audience(List.of("nitrogen-learner-internal")).claim("azp", "delivery-service")
                .claim("nitrogen_principal_type", "service").claim("scope", scope).build());
    }

    private static Jwt.Builder token() {
        return Jwt.withTokenValue("test-token").header("alg", "RS256").issuer(ISSUER);
    }
}
