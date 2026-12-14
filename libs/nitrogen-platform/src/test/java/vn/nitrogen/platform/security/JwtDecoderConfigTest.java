package vn.nitrogen.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.Jwt;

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
    void localAllowsClaimResolverWhenExplicitlyEnabled() {
        withProfiles("local")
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
    void localBlocksClaimResolverWhenFlagIsAbsent() {
        assertClaimResolverBlocked(withProfiles("local"));
    }

    @Test
    void localBlocksClaimResolverWhenFlagIsFalse() {
        assertClaimResolverBlocked(withProfiles("local")
                .withPropertyValues("nitrogen.security.jwt.allow-claim-account-resolver=false"));
    }

    @Test
    void prodBlocksClaimResolverEvenWhenFlagIsTrue() {
        assertClaimResolverBlocked(withProfiles("prod")
                .withPropertyValues("nitrogen.security.jwt.allow-claim-account-resolver=true"));
    }

    @Test
    void prodBlocksClaimResolverEvenWhenLocalIsAlsoActive() {
        assertClaimResolverBlocked(withProfiles("local", "prod")
                .withPropertyValues("nitrogen.security.jwt.allow-claim-account-resolver=true"));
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
