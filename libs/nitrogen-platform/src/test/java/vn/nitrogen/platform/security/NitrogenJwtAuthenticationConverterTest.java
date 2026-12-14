package vn.nitrogen.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

class NitrogenJwtAuthenticationConverterTest {
    @Test
    void serviceTokenUserScopeAndSkipAccountResolver(){
        AccountResolver resolver = jwt -> {
            throw new AssertionError("Service token must skip AccountResolver");
        };
        var converter = new NitrogenJwtAuthenticationConverter(
                resolver,
                Set.of("nitrogen-web"),
                Set.of("delivery-service"),
                "nitrogen-api",
                Set.of("nitrogen-learner-internal")
        );
        Jwt jwt = Jwt.withTokenValue("fixture-token")
                .header("alg", "RS256")
                .claim("iss", "https://auth.example.test/realms/nitrogen")
                .subject("delivery-service-account")
                .audience(List.of("nitrogen-learner-internal"))
                .claim("azp", "delivery-service")
                .claim("nitrogen_principal_type", "service")
                .claim("scope", "accounts:read")
                .claim("roles", List.of("ADMIN"))
                .build();

        var authentication = converter.convert(jwt);
        assertThat(authentication.getPrincipal()).isInstanceOf(NitrogenServicePrincipal.class);
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("SCOPE_accounts:read");

    }

    @Test
    void serviceTokenWithoutInternalAudienceIsRejected() {
        var converter = converter(jwt -> {
            throw new AssertionError("Service token must skip AccountResolver");
        });
        Jwt jwt = token("delivery-service", "service", "nitrogen-api");

        assertThatThrownBy(() -> converter.convert(jwt))
                .isInstanceOf(InvalidBearerTokenException.class);
    }

    @Test
    void userTokenWithInternalAudienceOnlyIsRejectedBeforeAccountLookup() {
        var converter = converter(jwt -> {
            throw new AssertionError("Token with the wrong audience must not reach AccountResolver");
        });
        Jwt jwt = token("nitrogen-web", "user", "nitrogen-learner-internal");

        assertThatThrownBy(() -> converter.convert(jwt))
                .isInstanceOf(InvalidBearerTokenException.class);
    }

    private static NitrogenJwtAuthenticationConverter converter(AccountResolver resolver) {
        return new NitrogenJwtAuthenticationConverter(
                resolver,
                Set.of("nitrogen-web"),
                Set.of("delivery-service"),
                "nitrogen-api",
                Set.of("nitrogen-learner-internal"));
    }

    private static Jwt token(String clientId, String principalType, String audience) {
        return Jwt.withTokenValue("fixture-token")
                .header("alg", "RS256")
                .claim("iss", "https://auth.example.test/realms/nitrogen")
                .subject("subject-1")
                .audience(List.of(audience))
                .claim("azp", clientId)
                .claim("nitrogen_principal_type", principalType)
                .build();
    }
}
