package vn.nitrogen.platform.security;

import java.util.Collection;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Authentication cho request mang bearer JWT đã được liên kết với user.
 *
 * <p>Chỉ dùng cho user principal; token của service dùng
 * {@code UsernamePasswordAuthenticationToken} với {@link NitrogenServicePrincipal}.
 *
 * <p>{@link #getName()} là {@code userId}, nên cột audit
 * ({@code JpaAuditingConfig}) ghi id Nitrogen chứ không ghi {@code sub}.
 */
public final class NitrogenAuthenticationToken extends AbstractAuthenticationToken {

    private final NitrogenPrincipal principal;
    private final transient Jwt token;

    public NitrogenAuthenticationToken(
            NitrogenPrincipal principal, Jwt token, Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.principal = principal;
        this.token = token;
        setAuthenticated(true);
    }

    @Override
    public NitrogenPrincipal getPrincipal() {
        return principal;
    }

    @Override
    public Jwt getCredentials() {
        return token;
    }

    @Override
    public String getName() {
        return principal.userId().toString();
    }
}
