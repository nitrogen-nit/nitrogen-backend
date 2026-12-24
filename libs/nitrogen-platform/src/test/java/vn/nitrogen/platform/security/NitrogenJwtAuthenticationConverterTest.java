package vn.nitrogen.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

class NitrogenJwtAuthenticationConverterTest {

    private static final UUID USER_ID =
            UUID.fromString("7f0c8f8e-1c2d-4a51-9b0e-3a7d2b6c9e01");

    @Test
    void serviceTokenUserScopeAndSkipAccountResolver(){
        AccountResolver resolver = jwt -> {
            throw new AssertionError("Service token must skip AccountResolver");
        };
        var converter = converter(resolver);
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

    @Test
    void activeUserGetsNitrogenPrincipalWithKnownRolesOnly() {
        var converter = converter(jwt -> new AccountResolver.Active(USER_ID));
        Jwt jwt = Jwt.withTokenValue("fixture-token")
                .headers(headers -> headers.put("alg", "RS256"))
                .claims(claims -> claims.putAll(userToken().getClaims()))
                .claim("scope", "openid")
                .claim("realm_access", Map.of("roles", List.of(
                        "STUDENT", "offline_access", "uma_authorization", "default-roles-nitrogen")))
                .build();

        var authentication = converter.convert(jwt);

        assertThat(authentication).isInstanceOf(NitrogenAuthenticationToken.class);
        assertThat(authentication.getPrincipal())
                .isInstanceOfSatisfying(NitrogenPrincipal.class, principal -> {
                    assertThat(principal.userId()).isEqualTo(USER_ID);
                    assertThat(principal.roles()).containsExactly("STUDENT");
                });
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("SCOPE_openid", "ROLE_STUDENT", "PRINCIPAL_USER");
    }

    @Test
    void unknownAccountIsRejectedWhenUnprovisionedNotAllowed() {
        var converter = converter(jwt -> new AccountResolver.Unknown(), false);

        assertThatThrownBy(() -> converter.convert(userToken()))
                .isInstanceOf(InvalidBearerTokenException.class)
                .hasMessage("Account is unavailable");
    }

    @Test
    void unknownAccountBecomesUnprovisionedWhenAllowed() {
        var converter = converter(jwt -> new AccountResolver.Unknown(), true);
        Jwt jwt = Jwt.withTokenValue("fixture-token")
                .headers(headers -> headers.put("alg", "RS256"))
                .claims(claims -> claims.putAll(userToken().getClaims()))
                .claim("scope", "openid accounts:read")
                .claim("realm_access", Map.of("roles", List.of("STUDENT", "ADMIN")))
                .claim("roles", List.of("TEACHER"))
                .build();

        var authentication = converter.convert(jwt);

        assertThat(authentication).isInstanceOf(NitrogenUnprovisionedToken.class);
        assertThat(authentication.isAuthenticated()).isTrue();
        assertThat(authentication.getCredentials()).isSameAs(jwt);
        assertThat(authentication.getPrincipal()).isEqualTo(new NitrogenUnprovisionedPrincipal(
                "https://auth.example.test/realms/nitrogen", "subject-1"));
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("PRINCIPAL_UNPROVISIONED");
    }

    @Test
    void activeAccountIsNotTreatedAsUnprovisionedWhenFlagIsOn() {
        var converter = converter(jwt -> new AccountResolver.Active(USER_ID), true);

        var authentication = converter.convert(userToken());

        assertThat(authentication).isInstanceOf(NitrogenAuthenticationToken.class);
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("PRINCIPAL_USER");
    }

    @ParameterizedTest
    @CsvSource({
            "other-client, user, nitrogen-api",
            "delivery-service, user, nitrogen-api",
            "nitrogen-web, service, nitrogen-learner-internal",
            "nitrogen-web, user, nitrogen-learner-internal",
            "'', user, nitrogen-api"
    })
    void unprovisionedFlagDoesNotBypassClientTypeOrAudienceChecks(
            String clientId, String principalType, String audience) {
        var converter = converter(jwt -> {
            throw new AssertionError("Rejected token must not reach AccountResolver");
        }, true);

        assertThatThrownBy(() -> converter.convert(token(clientId, principalType, audience)))
                .isInstanceOf(InvalidBearerTokenException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void inactiveAccountIsRejectedEvenWhenUnprovisionedAllowed(boolean allowUnprovisionedUsers) {
        var converter = converter(jwt -> new AccountResolver.Inactive(), allowUnprovisionedUsers);

        assertThatThrownBy(() -> converter.convert(userToken()))
                .isInstanceOf(InvalidBearerTokenException.class)
                .hasMessage("Account is unavailable");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void unavailableResolverIsNotReportedAsInvalidToken(boolean allowUnprovisionedUsers) {
        var converter = converter(jwt -> new AccountResolver.Unavailable(), allowUnprovisionedUsers);

        assertThatThrownBy(() -> converter.convert(userToken()))
                .isInstanceOf(AccountResolutionUnavailableException.class);
    }

    private static NitrogenJwtAuthenticationConverter converter(AccountResolver resolver) {
        return converter(resolver, false);
    }

    private static NitrogenJwtAuthenticationConverter converter(
            AccountResolver resolver, boolean allowUnprovisionedUsers) {
        return new NitrogenJwtAuthenticationConverter(
                resolver,
                Set.of("nitrogen-web"),
                Set.of("delivery-service"),
                "nitrogen-api",
                Set.of("nitrogen-learner-internal"),
                allowUnprovisionedUsers);
    }

    private static Jwt userToken() {
        return token("nitrogen-web", "user", "nitrogen-api");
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
