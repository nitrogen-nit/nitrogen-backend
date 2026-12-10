package vn.nitrogen.platform.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * Đổi JWT đã kiểm chữ ký thành {@link NitrogenAuthenticationToken}.
 *
 * <p>Authority: {@code scope}/{@code scp} → {@code SCOPE_*}, claim {@code roles}
 * → {@code ROLE_*}. Issuer nào cũng phải phát {@code roles} cùng hình dạng (mảng
 * chuỗi) — với Keycloak là việc của protocol mapper.
 *
 * <p>Token hợp lệ nhưng không gắn với user {@code ACTIVE} nào bị từ chối như
 * token không hợp lệ (401): với Nitrogen, token của tài khoản đã khoá coi như
 * đã bị thu hồi. Việc tra cứu chạy ở mỗi request — đó là cái giá để khoá tài
 * khoản có hiệu lực ngay, không đợi token hết hạn.
 */
public class NitrogenJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    static final String ROLES_CLAIM = "roles";
    private static final String ROLE_PREFIX = "ROLE_";

    private final AccountResolver accounts;
    private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();

    public NitrogenJwtAuthenticationConverter(AccountResolver accounts) {
        this.accounts = accounts;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String issuer = jwt.getIssuer().toString();
        String subject = jwt.getSubject();
        UUID userId = accounts.resolveActiveUserId(issuer, subject)
                .orElseThrow(() -> new InvalidBearerTokenException("Account is not linked or not active"));
        return new NitrogenAuthenticationToken(
                new NitrogenPrincipal(userId, issuer, subject), jwt, authorities(jwt));
    }

    private Collection<GrantedAuthority> authorities(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
        List<String> roles = jwt.getClaimAsStringList(ROLES_CLAIM);
        if (roles != null) {
            roles.stream()
                    .filter(role -> role != null && !role.isBlank())
                    .map(role -> new SimpleGrantedAuthority(ROLE_PREFIX + role.strip().toUpperCase(Locale.ROOT)))
                    .distinct()
                    .forEach(authorities::add);
        }
        return authorities;
    }
}
