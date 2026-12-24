package vn.nitrogen.platform.security;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Signed JWTs through the real security filter and a local HTTP JWKS endpoint.
 *
 * <p>Issuer-agnostic: the same checks apply to Spring Authorization Server and Keycloak.
 */
@Tag("unit")
class OidcResourceServerTest {

    private static final String ISSUER = "https://sso.nitrogen.example/realms/nitrogen";
    private static final String AUDIENCE = "nitrogen-api";
    private static final String USER_CLIENT = "nitrogen-web";
    private static final String LINKED_SUBJECT = "linked-subject";
    private static final String UNLINKED_SUBJECT = "unlinked-subject";
    private static final String UNAVAILABLE_SUBJECT = "unavailable-subject";
    private static final UUID LINKED_USER_ID = UUID.fromString("7f0c8f8e-1c2d-4a51-9b0e-3a7d2b6c9e01");
    private static HttpServer jwks;
    private static volatile boolean jwksAvailable = true;
    private static RSAKey signingKey;
    private static RSAKey otherKey;
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;

    @BeforeAll
    static void startJwks() throws Exception {
        signingKey = new RSAKeyGenerator(2048).keyID("oidc-test-key").generate();
        otherKey = new RSAKeyGenerator(2048).keyID("oidc-test-key").generate();
        byte[] body = new JWKSet(signingKey.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwks.createContext("/certs", exchange -> {
            if (!jwksAvailable) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
                return;
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        jwks.start();
    }

    @AfterAll
    static void stopJwks() {
        if (jwks != null) {
            jwks.stop(0);
        }
    }

    @BeforeEach
    void createContext() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.getEnvironment().setActiveProfiles("oidc");
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                "nitrogen.security.jwt.issuer-uri", ISSUER,
                "nitrogen.security.jwt.jwk-set-uri", "http://127.0.0.1:" + jwks.getAddress().getPort() + "/certs",
                "nitrogen.security.jwt.audience", AUDIENCE,
                "nitrogen.security.jwt.user-clients[0]", USER_CLIENT)));
        context.register(WebConfig.class);
        context.refresh();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void closeContext() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void acceptsSignedTokenForConfiguredIssuerAndAudience() throws Exception {
        request(token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey), 200);
    }

    @Test
    void rejectsMissingCredentials() throws Exception {
        mvc.perform(get("/protected-test"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", startsWith("Bearer")))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
    }

    @Test
    void invalidTokenKeepsBearerChallengeAndReturnsProblem() throws Exception {
        mvc.perform(get("/protected-test").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("invalid_token")))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.detail").value("Authentication is required."));
    }

    @Test
    void returns503WhenJwksCannotBeLoaded() throws Exception {
        String bearer = token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey);
        jwksAvailable = false;
        try {
            mvc.perform(get("/protected-test").header("Authorization", "Bearer " + bearer))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().doesNotExist("WWW-Authenticate"))
                    .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
        } finally {
            jwksAvailable = true;
        }
    }

    @Test
    void rejectsWrongIssuer() throws Exception {
        request(token("https://other.example/realms/other", AUDIENCE,
                Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey), 401);
    }

    @Test
    void rejectsWrongAudience() throws Exception {
        request(token(ISSUER, "other-api", Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey), 401);
    }

    @Test
    void rejectsExpiredToken() throws Exception {
        request(token(ISSUER, AUDIENCE, Instant.now().minusSeconds(120), LINKED_SUBJECT, signingKey), 401);
    }

    @Test
    void rejectsWrongSignature() throws Exception {
        request(token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, otherKey), 401);
    }

    @Test
    void rejectsMissingExpiration() throws Exception {
        request(token(ISSUER, AUDIENCE, null, LINKED_SUBJECT, signingKey), 401);
    }

    @Test
    void rejectsMissingSubject() throws Exception {
        request(token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), null, signingKey), 401);
    }

    @Test
    void permitsBearerPostWithoutCsrfButRequiresAuthentication() throws Exception {
        String bearer = token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey);
        mvc.perform(post("/protected-test").header("Authorization", "Bearer " + bearer))
                .andExpect(status().isOk());
        mvc.perform(post("/protected-test")).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsTokenWithoutRequiredScope() throws Exception {
        String bearer = token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey);
        mvc.perform(get("/scoped-test").header("Authorization", "Bearer " + bearer))
                .andExpect(status().isForbidden());
    }

    @Test
    void permitsTokenWithRequiredScope() throws Exception {
        String bearer = token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey,
                "practice:read");
        mvc.perform(get("/scoped-test").header("Authorization", "Bearer " + bearer))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsValidTokenWhoseSubjectIsNotLinkedToAnActiveUser() throws Exception {
        request(token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), UNLINKED_SUBJECT, signingKey), 401);
    }

    @Test
    void exposesNitrogenUserIdRatherThanSubjectAsPrincipal() throws Exception {
        String bearer = token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey);
        mvc.perform(get("/principal-test").header("Authorization", "Bearer " + bearer))
                .andExpect(status().isOk())
                .andExpect(content().string(LINKED_USER_ID + "|" + ISSUER + "|" + LINKED_SUBJECT));
    }

    @Test
    void mapsRolesClaimToRoleAuthorities() throws Exception {
        String teacher = token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey,
                null, List.of("teacher"));
        mvc.perform(get("/role-test").header("Authorization", "Bearer " + teacher))
                .andExpect(status().isOk());

        String student = token(ISSUER, AUDIENCE, Instant.now().plusSeconds(300), LINKED_SUBJECT, signingKey,
                null, List.of("student"));
        mvc.perform(get("/role-test").header("Authorization", "Bearer " + student))
                .andExpect(status().isForbidden());
    }

    private void request(String token, int expectedStatus) throws Exception {
        mvc.perform(get("/protected-test").header("Authorization", "Bearer " + token))
                .andExpect(status().is(expectedStatus));
    }

    private String token(String issuer, String audience, Instant expiresAt, String subject, RSAKey key)
            throws Exception {
        return token(issuer, audience, expiresAt, subject, key, null);
    }

    private String token(String issuer, String audience, Instant expiresAt, String subject, RSAKey key, String scope)
            throws Exception {
        return token(issuer, audience, expiresAt, subject, key, scope, null);
    }

    private String token(String issuer, String audience, Instant expiresAt, String subject, RSAKey key, String scope,
            List<String> roles) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(issuer).audience(audience).subject(subject).claim("scope", scope)
                .claim("typ", "Bearer")
                .claim("azp", USER_CLIENT)
                .claim("nitrogen_principal_type", "user")
                .claim(NitrogenJwtAuthenticationConverter.ROLES_CLAIM, roles)
                .issueTime(Date.from(Instant.now().minusSeconds(300)))
                .expirationTime(expiresAt == null ? null : Date.from(expiresAt))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtDecoderConfig.class, ProtectedController.class})
    static class WebConfig {

        @Bean
        AccountResolver accountResolver() {
            return jwt -> {
                if (!ISSUER.equals(jwt.getClaimAsString("iss"))) {
                    return new AccountResolver.Unknown();
                }

                return switch (jwt.getSubject()) {
                    case LINKED_SUBJECT -> new AccountResolver.Active(LINKED_USER_ID);
                    case UNAVAILABLE_SUBJECT -> new AccountResolver.Unavailable();
                    case null, default -> new AccountResolver.Unknown();
                };
            };
        }
    }

    @Test
    void returns503WhenAccountLookupIsUnavailable() throws Exception {
        String bearer = token(
                ISSUER,
                AUDIENCE,
                Instant.now().plusSeconds(300),
                UNAVAILABLE_SUBJECT,
                signingKey);

        mvc.perform(get("/protected-test").header("Authorization", "Bearer " + bearer))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
    }
    @RestController
    static class ProtectedController {
        @GetMapping("/protected-test")
        public String read() {
            return "ok";
        }

        @PostMapping("/protected-test")
        public String write() {
            return "ok";
        }

        @GetMapping("/principal-test")
        public String principal(@AuthenticationPrincipal NitrogenPrincipal principal) {
            return principal.userId() + "|" + principal.issuer() + "|" + principal.subject();
        }

        @GetMapping("/role-test")
        @PreAuthorize("hasRole('TEACHER')")
        public String role() {
            return "ok";
        }

        @GetMapping("/scoped-test")
        @PreAuthorize("hasAuthority('SCOPE_practice:read')")
        public String scoped() {
            return "ok";
        }
    }
}
