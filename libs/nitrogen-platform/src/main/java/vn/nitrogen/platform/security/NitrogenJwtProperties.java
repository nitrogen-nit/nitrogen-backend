package vn.nitrogen.platform.security;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.Set;

/**
 * Cấu hình resource server, prefix {@code nitrogen.security.jwt}.
 *
 * <p>Chỉ được bind khi {@link JwtDecoderConfig} bật, tức khi có
 * {@code nitrogen.security.jwt.issuer-uri}. Thiếu issuer, JWKS hoặc audience
 * thì service không khởi động được.
 *
 * @param issuerUri   giá trị claim {@code iss} chấp nhận, ví dụ
 *                    {@code https://auth.nitrogen.vn/realms/nitrogen}
 * @param jwkSetUri   nơi lấy khoá công khai để kiểm chữ ký, ví dụ
 *                    {@code .../realms/nitrogen/protocol/openid-connect/certs}
 * @param audience    giá trị phải có trong claim {@code aud}
 * @param tokenType   giá trị claim {@code typ} chấp nhận; rỗng thì bỏ qua kiểm tra.
 *                    Keycloak: access token là {@code Bearer}, ID token là {@code ID}
 * @param userIdClaim claim chứa user id Nitrogen (UUID), mặc định {@code sub}; chỉ
 *                    {@link ClaimAccountResolver} dùng
 * @param userClients client ({@code azp}) được phép gửi token người dùng, ví dụ
 *                    {@code nitrogen-web}; rỗng thì mọi token người dùng bị 401
 * @param serviceClients client ({@code azp}) được phép gọi với tư cách service, ví dụ
 *                    {@code delivery-service}; rỗng thì mọi token service bị 401
 * @param serviceAudiences audience bổ sung mà service này chấp nhận cho token service, tức
 *                    audience của API nội bộ của chính nó, ví dụ learner dùng
 *                    {@code nitrogen-learner-internal}; token người dùng vẫn phải có
 *                    {@code audience}
 * @param allowClaimAccountResolver cho phép {@link JwtDecoderConfig} dùng
 *                    {@link ClaimAccountResolver} khi service không khai báo
 *                    {@link AccountResolver}; chỉ có hiệu lực ở profile test
 */
@Validated
@ConfigurationProperties("nitrogen.security.jwt")
public record NitrogenJwtProperties(
        @NotBlank String issuerUri,
        @NotBlank String jwkSetUri,
        @NotBlank String audience,
        @DefaultValue("Bearer") String tokenType,
        @DefaultValue("sub") String userIdClaim,
        Set<String> userClients,
        Set<String> serviceClients,
        Set<String> serviceAudiences,
        @DefaultValue("false") boolean allowClaimAccountResolver,
        @DefaultValue("false") boolean allowUnprovisionedUsers) {

    public NitrogenJwtProperties {
        userClients = userClients == null ? Set.of() : Set.copyOf(userClients);
        serviceClients = serviceClients == null ? Set.of() : Set.copyOf(serviceClients);
        serviceAudiences = serviceAudiences == null ? Set.of() : Set.copyOf(serviceAudiences);
    }
}
