package vn.nitrogen.platform.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * OIDC resource server: chỉ kiểm access token, không phát token.
 *
 * <p>Bật khi có {@code nitrogen.security.jwt.issuer-uri} (dev/prod bắt buộc; local và
 * test không khai báo nên không có resource server). Không gắn với issuer cụ thể:
 * Keycloak hay Spring Authorization Server chỉ khác nhau ở issuer, JWKS và audience
 * trong {@link NitrogenJwtProperties}.
 *
 * <p>Khi bean {@link JwtDecoder} tồn tại, {@link SecurityConfig} bật
 * {@code oauth2ResourceServer} với {@link NitrogenJwtAuthenticationConverter}.
 *
 * <p>{@link AccountResolver} cho converter được chọn theo thứ tự:
 * <ol>
 *   <li>bean {@code AccountResolver} của service (learner tra database, service khác tra
 *       projection);</li>
 *   <li>{@link ClaimAccountResolver} nếu {@code allow-claim-account-resolver=true} và profile
 *       là local/dev/test, không phải staging/prod;</li>
 *   <li>resolver luôn trả {@link AccountResolver.Unavailable}: mọi token người dùng nhận 503
 *       cho tới khi service khai báo resolver thật. Thiếu cấu hình thì đóng, không mở.</li>
 * </ol>
 */
@Configuration
@ConditionalOnProperty(prefix = "nitrogen.security.jwt", name = "issuer-uri")
@EnableConfigurationProperties(NitrogenJwtProperties.class)
public class JwtDecoderConfig {

    @Bean
    JwtDecoder nitrogenJwtDecoder(NitrogenJwtProperties props) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(props.jwkSetUri())
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(NitrogenJwtValidators.create(props));
        return decoder;
    }

    @Bean
    NitrogenJwtAuthenticationConverter nitrogenJwtAuthenticationConverter(
            NitrogenJwtProperties props,
            ObjectProvider<AccountResolver> resolvers,
            Environment environment) {

        AccountResolver resolver = resolvers.getIfAvailable();

        if (resolver == null) {
            boolean claimResolverAllowed = props.allowClaimAccountResolver()
                    && environment.acceptsProfiles(
                    Profiles.of("(local | dev | test) & !staging & !prod"));

            resolver = claimResolverAllowed
                    ? new ClaimAccountResolver(props.userIdClaim())
                    : jwt -> new AccountResolver.Unavailable();
        }

        return new NitrogenJwtAuthenticationConverter(
                resolver,
                props.userClients(),
                props.serviceClients(),
                props.audience(),
                props.serviceAudiences());
    }
}
