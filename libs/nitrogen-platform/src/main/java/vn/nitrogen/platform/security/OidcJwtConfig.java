package vn.nitrogen.platform.security;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * OIDC resource server: chỉ kiểm access token, không phát token.
 *
 * <p>Không gắn với issuer cụ thể nào — Spring Authorization Server hay Keycloak
 * đều chỉ là issuer/JWKS/audience khác nhau trong cấu hình.
 */
@Configuration
@Profile("oidc")
public class OidcJwtConfig {

    @Bean
    public JwtDecoder oidcJwtDecoder(
            @Value("${nitrogen.security.oidc.issuer-uri}") String issuer,
            @Value("${nitrogen.security.oidc.jwk-set-uri}") String jwkSetUri,
            @Value("${nitrogen.security.oidc.audience}") String audience) {
        if (issuer.isBlank() || jwkSetUri.isBlank() || audience.isBlank()) {
            throw new IllegalArgumentException("OIDC issuer, JWKS URI and audience must not be blank");
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<Jwt>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                        audiences -> audiences != null && audiences.contains(audience)),
                new JwtClaimValidator<String>(JwtClaimNames.SUB,
                        subject -> subject != null && !subject.isBlank()),
                new JwtClaimValidator<Instant>(JwtClaimNames.EXP, Objects::nonNull)));
        return decoder;
    }

    @Bean
    public NitrogenJwtAuthenticationConverter nitrogenJwtAuthenticationConverter(AccountResolver accounts) {
        return new NitrogenJwtAuthenticationConverter(accounts);
    }
}
