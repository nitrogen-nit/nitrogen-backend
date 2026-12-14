package vn.nitrogen.platform.security;

import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * {@link AccountResolver} chỉ dành cho local/dev/test: đọc UUID người dùng thẳng từ một
 * claim của token (mặc định {@code sub}).
 *
 * <p>Không tra database nên không biết tài khoản có bị khoá hay không: chỉ trả
 * {@link AccountResolver.Active}, hoặc {@link AccountResolver.Unknown} khi claim thiếu,
 * rỗng hoặc không phải UUID.
 *
 * <p>Không phải bean. {@link JwtDecoderConfig} chỉ tạo nó khi service không khai báo
 * {@code AccountResolver}, {@code nitrogen.security.jwt.allow-claim-account-resolver=true}
 * và profile là local/dev/test, không phải staging/prod.
 */
public final class ClaimAccountResolver implements AccountResolver {

    private final String userIdClaim;

    public ClaimAccountResolver(String userIdClaim) {
        this.userIdClaim = userIdClaim;
    }

    @Override
    public Resolution resolve(Jwt jwt) {
        Object claim = jwt.getClaims().get(userIdClaim);

        if (!(claim instanceof String value) || value.isBlank()) {
            return new Unknown();
        }

        try {
            return new Active(UUID.fromString(value));
        } catch (IllegalArgumentException ex) {
            return new Unknown();
        }
    }
}
