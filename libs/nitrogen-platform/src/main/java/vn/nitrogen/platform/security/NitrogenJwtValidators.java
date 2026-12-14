package vn.nitrogen.platform.security;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.util.StringUtils;

/**
 * Bộ kiểm claim cho access token, dùng chung cho {@link JwtDecoderConfig} và test.
 *
 * <p>Token chỉ được chấp nhận khi đúng {@code iss}, {@code aud} chứa {@code audience} hoặc
 * một giá trị của {@code service-audiences}, có {@code sub}, còn hạn ({@code exp} bắt buộc, {@code nbf}, lệch giờ
 * tối đa 60 giây) và — nếu cấu hình — đúng claim {@code typ}. Tách ra hàm tĩnh để
 * test chạy đúng bộ kiểm của production với decoder dùng khoá test.
 */
public final class NitrogenJwtValidators {

    private NitrogenJwtValidators() {
    }

    public static OAuth2TokenValidator<Jwt> create(NitrogenJwtProperties props) {
        JwtTimestampValidator timestamps = new JwtTimestampValidator();   // exp, nbf (lệch giờ 60s)
        timestamps.setAllowEmptyExpiryClaim(false);                     // token không có exp bị từ chối

        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>(5);
        validators.add(new JwtIssuerValidator(props.issuerUri()));
        validators.add(audience(props));
        validators.add(new JwtClaimValidator<String>(JwtClaimNames.SUB, StringUtils::hasText));
        validators.add(timestamps);
        if (StringUtils.hasText(props.tokenType())) {
            // Keycloak: access token có typ=Bearer, ID token có typ=ID — chặn dùng ID token gọi API.
            validators.add(new JwtClaimValidator<String>("typ", props.tokenType()::equals));
        }
        // Thêm các kiểm tra mặc định còn lại (header typ, x5t); giữ timestamps ở trên.
        return JwtValidators.createDefaultWithValidators(validators);
    }

    /**
     * {@code aud} phải chứa {@code audience} (token người dùng) hoặc một trong
     * {@code service-audiences} (token service gọi API nội bộ). Ràng buộc audience theo đúng
     * loại principal nằm ở {@link NitrogenJwtAuthenticationConverter}.
     */
    private static OAuth2TokenValidator<Jwt> audience(NitrogenJwtProperties props) {
        Set<String> accepted = new LinkedHashSet<>();
        accepted.add(props.audience());
        accepted.addAll(props.serviceAudiences());
        OAuth2Error error = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "The aud claim is not valid", null);
        return jwt -> {
            List<String> audiences = jwt.getAudience();
            boolean valid = audiences != null && audiences.stream().anyMatch(accepted::contains);
            return valid ? OAuth2TokenValidatorResult.success() : OAuth2TokenValidatorResult.failure(error);
        };
    }
}
