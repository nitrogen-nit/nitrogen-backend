package vn.nitrogen.platform.security;

import java.util.Collection;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

public final class NitrogenUnprovisionedToken extends AbstractAuthenticationToken {

    public static final String AUTHORITY = "PRINCIPAL_UNPROVISIONED";

    private final NitrogenUnprovisionedPrincipal principal;
    private final transient Jwt token;

    public NitrogenUnprovisionedToken(NitrogenUnprovisionedPrincipal principal, Jwt token,
                                      Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.principal = principal;
        this.token = token;
        setAuthenticated(true);
    }

    @Override public NitrogenUnprovisionedPrincipal getPrincipal() { return principal; }
    @Override public Jwt getCredentials() { return token; }
    @Override public String getName() { return principal.subject(); }
}
