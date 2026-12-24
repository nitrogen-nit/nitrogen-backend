package vn.nitrogen.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

class JwtDecoderConfigTest {

    private static final String ISSUER = "https://auth.example.test/realms/nitrogen";
    private static final UUID USER_ID =
            UUID.fromString("7f0c8f8e-1c2d-4a51-9b0e-3a7d2b6c9e01");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(JwtDecoderConfig.class)
            .withPropertyValues(
                    "nitrogen.security.jwt.issuer-uri=" + ISSUER,
                    "nitrogen.security.jwt.jwk-set-uri=" + ISSUER + "/certs",
                    "nitrogen.security.jwt.audience=nitrogen-api",
                    "nitrogen.security.jwt.user-clients[0]=nitrogen-web");

    @Test
    void testAllowsClaimResolverWhenExplicitlyEnabled() {
        withProfiles("test")
                .withPropertyValues("nitrogen.security.jwt.allow-claim-account-resolver=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();

                    var converter = context.getBean(NitrogenJwtAuthenticationConverter.class);
                    var authentication = converter.convert(userJwt());

                    assertThat(authentication.getPrincipal())
                            .isInstanceOfSatisfying(NitrogenPrincipal.class,
                                    principal -> assertThat(principal.userId()).isEqualTo(USER_ID));
                });
    }

    @Test
    void testBlocksClaimResolverWhenFlagIsAbsent() {
        assertClaimResolverBlocked(withProfiles("test"));
    }

    @Test
    void testBlocksClaimResolverWhenFlagIsFalse() {
        assertClaimResolverBlocked(withProfiles("test")
                .withPropertyValues("nitrogen.security.jwt.allow-claim-account-resolver=false"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "dev", "prod"})
    void deployedProfilesBlockClaimResolverEvenWhenFlagIsTrue(String profile) {
        assertClaimResolverBlocked(withProfiles(profile)
                .withPropertyValues("nitrogen.security.jwt.allow-claim-account-resolver=true"));
        assertClaimResolverBlocked(withProfiles("test", profile)
                .withPropertyValues("nitrogen.security.jwt.allow-claim-account-resolver=true"));
    }

    @Test
    void unknownAccountIsRejectedByDefault() {
        withUnknownAccount().run(context -> {
            var converter = context.getBean(NitrogenJwtAuthenticationConverter.class);
            assertThatThrownBy(() -> converter.convert(userJwt()))
                    .isInstanceOf(InvalidBearerTokenException.class);
        });
    }

    @Test
    void allowUnprovisionedUsersPropertyReachesConverter() {
        withUnknownAccount()
                .withPropertyValues("nitrogen.security.jwt.allow-unprovisioned-users=true")
                .run(context -> {
                    var converter = context.getBean(NitrogenJwtAuthenticationConverter.class);
                    assertThat(converter.convert(userJwt()))
                            .isInstanceOf(NitrogenUnprovisionedToken.class);
                });
    }

    @Test
    void hungJwksEndpointFailsWithinSeconds() throws Exception {
        String token = "eyJhbGciOiJSUzI1NiIsImtpZCI6ImsifQ.e30.c2ln";   // {"alg":"RS256","kid":"k"}, body {}
        // Nhận kết nối nhưng không bao giờ trả lời.
        try (ServerSocket hung = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            runner.withPropertyValues("nitrogen.security.jwt.jwk-set-uri=http://"
                            + hung.getInetAddress().getHostAddress() + ":" + hung.getLocalPort() + "/certs")
                    .run(context -> {
                        JwtDecoder decoder = context.getBean(JwtDecoder.class);
                        assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                                assertThatThrownBy(() -> decoder.decode(token))
                                        .isInstanceOf(JwtException.class)
                                        .isNotInstanceOf(BadJwtException.class));
                    });
        }
    }

    private ApplicationContextRunner withUnknownAccount() {
        return runner.withBean(AccountResolver.class, () -> jwt -> new AccountResolver.Unknown());
    }

    private ApplicationContextRunner withProfiles(String... profiles) {
        return runner.withInitializer(
                context -> context.getEnvironment().setActiveProfiles(profiles));
    }

    private static void assertClaimResolverBlocked(ApplicationContextRunner scenario) {
        scenario.run(context -> {
            assertThat(context).hasNotFailed();

            var converter = context.getBean(NitrogenJwtAuthenticationConverter.class);
            assertThatThrownBy(() -> converter.convert(userJwt()))
                    .isInstanceOf(AccountResolutionUnavailableException.class);
        });
    }

    private static Jwt userJwt() {
        return Jwt.withTokenValue("fixture-token")
                .header("alg", "RS256")
                .claim("iss", ISSUER)
                .subject(USER_ID.toString())
                .audience(List.of("nitrogen-api"))
                .claim("azp", "nitrogen-web")
                .claim("nitrogen_principal_type", "user")
                .build();
    }
}
