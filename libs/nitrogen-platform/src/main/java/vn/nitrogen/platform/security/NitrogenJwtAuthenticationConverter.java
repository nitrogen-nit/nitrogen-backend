package vn.nitrogen.platform.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Đổi JWT đã kiểm chữ ký và claim thành {@code Authentication} của Nitrogen.
 *
 * <p>Loại principal được quyết định bằng hai điều kiện cùng lúc: claim
 * {@code nitrogen_principal_type} (mapper trong realm gắn cố định theo client) và claim
 * {@code azp} nằm trong allowlist tương ứng của {@link NitrogenJwtProperties}:
 * <ul>
 *   <li>{@code user}, {@code azp} thuộc {@code user-clients} và {@code aud} chứa
 *       {@code audience} ⇒
 *       {@link NitrogenAuthenticationToken} với {@link NitrogenPrincipal}. {@code userId} lấy
 *       từ {@link AccountResolver}; authority = {@code SCOPE_*} + {@code ROLE_*} cho từng role
 *       + {@code PRINCIPAL_USER}.</li>
 *   <li>{@code service}, {@code azp} thuộc {@code service-clients} và {@code aud} chứa một
 *       giá trị của {@code service-audiences} ⇒ token
 *       {@code UsernamePasswordAuthenticationToken} với {@link NitrogenServicePrincipal}, chỉ
 *       có authority {@code SCOPE_*}.</li>
 *   <li>Còn lại (thiếu {@code azp}, sai loại, client ngoài allowlist, audience không khớp
 *       loại principal) ⇒
 *       {@link InvalidBearerTokenException} ⇒ 401 {@code invalid_token}.</li>
 * </ul>
 * Chỉ riêng {@code client_id} hay {@code azp} không đủ để xác định loại principal.
 *
 * <p>Role đọc từ {@code realm_access.roles} (mặc định của Keycloak) và claim phẳng
 * {@code roles}, chỉ giữ role Nitrogen ({@link #KNOWN_ROLES}), nên
 * {@link NitrogenPrincipal#roles()} và {@code hasRole(...)} luôn khớp nhau.
 *
 * <p>Kết quả của {@link AccountResolver}: {@code Inactive} và {@code Unknown} ⇒ 401
 * {@code invalid_token} với cùng thông điệp; {@code Unavailable} ⇒
 * {@link AccountResolutionUnavailableException} ⇒ 503. Khi {@code allow-unprovisioned-users}
 * bật, {@code Unknown} ⇒ {@link NitrogenUnprovisionedToken} chỉ có authority
 * {@code PRINCIPAL_UNPROVISIONED}, không mang role hay scope nào của token.
 */
public class NitrogenJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    static final String REALM_ACCESS_CLAIM = "realm_access";
    static final String ROLES_CLAIM = "roles";
    static final Set<String> KNOWN_ROLES = Set.of("STUDENT", "TEACHER", "ADMIN");
    private static final String ROLE_PREFIX = "ROLE_";

    private final AccountResolver accounts;
    private final Set<String> userClients;
    private final Set<String> serviceClients;
    private final String userAudience;
    private final Set<String> serviceAudiences;
    private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
    private final boolean allowUnprovisionedUsers;

    /**
     * @param accounts       tra tài khoản cho token người dùng
     * @param userClients    {@code azp} được phép gửi token người dùng
     * @param serviceClients {@code azp} được phép gọi với tư cách service
     * @param userAudience   audience bắt buộc của token người dùng ({@code nitrogen-api})
     * @param serviceAudiences audience chấp nhận cho token service (API nội bộ của service
     *                       này); rỗng thì service không nhận token service nào
     * @param allowUnprovisionedUsers cho token hợp lệ chưa có hồ sơ đi tiếp để gọi endpoint tạo hồ sơ
     */
    public NitrogenJwtAuthenticationConverter(
            AccountResolver accounts,
            Set<String> userClients,
            Set<String> serviceClients,
            String userAudience,
            Set<String> serviceAudiences,
            boolean allowUnprovisionedUsers) {
        this.allowUnprovisionedUsers = allowUnprovisionedUsers;
        this.accounts = accounts;
        this.userClients = Set.copyOf(userClients);
        this.serviceClients = Set.copyOf(serviceClients);
        this.userAudience = userAudience;
        this.serviceAudiences = Set.copyOf(serviceAudiences);
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Object principalType = jwt.getClaims().get("nitrogen_principal_type");
        Object authorizedParty = jwt.getClaims().get("azp");
        if(!(authorizedParty instanceof String clientId) || clientId.isBlank()){
            throw new InvalidBearerTokenException("Missing or invalid authorized client");
        }

        if ("service".equals(principalType)
                && serviceClients.contains(clientId)
                && hasAnyAudience(jwt, serviceAudiences)) {
            var principal = new NitrogenServicePrincipal(
                    clientId,
                    jwt.getClaimAsString(JwtClaimNames.ISS),
                    jwt.getSubject()
            );
            return UsernamePasswordAuthenticationToken.authenticated(principal, null, scopes.convert(jwt));
        }

        if ("user".equals(principalType)
                && userClients.contains(clientId)
                && hasAnyAudience(jwt, Set.of(userAudience))) {
            AccountResolver.Resolution resolution = accounts.resolve(jwt);
            if (resolution instanceof AccountResolver.Unknown && allowUnprovisionedUsers) {
                var unprovisioned = new NitrogenUnprovisionedPrincipal(
                        jwt.getClaimAsString(JwtClaimNames.ISS), jwt.getSubject());
                return new NitrogenUnprovisionedToken(unprovisioned, jwt,
                        List.of(new SimpleGrantedAuthority(NitrogenUnprovisionedToken.AUTHORITY)));
            }
            UUID userId = switch (resolution) {
                case AccountResolver.Active active -> active.userId();
                case AccountResolver.Inactive ignored ->
                        throw new InvalidBearerTokenException("Account is unavailable");
                case AccountResolver.Unknown ignored ->
                        throw new InvalidBearerTokenException("Account is unavailable");
                case AccountResolver.Unavailable ignored ->
                        throw new AccountResolutionUnavailableException();
            };
            Set<String> roles = roles(jwt);
            var principal = new NitrogenPrincipal(
                    userId,
                    jwt.getClaimAsString(JwtClaimNames.ISS),
                    jwt.getSubject(),
                    roles
            );
            var granted = new ArrayList<>(authorities(jwt, roles));
            granted.add(new SimpleGrantedAuthority("PRINCIPAL_USER"));
            return new NitrogenAuthenticationToken(principal, jwt, granted);
        }
        throw new InvalidBearerTokenException("Unsupported principal or client");
    }

    private static boolean hasAnyAudience(Jwt jwt, Set<String> accepted) {
        List<String> audiences = jwt.getAudience();
        return audiences != null && audiences.stream().anyMatch(accepted::contains);
    }

    private Collection<GrantedAuthority> authorities(Jwt jwt, Set<String> roles) {
        List<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
        roles.forEach(role -> authorities.add(new SimpleGrantedAuthority(ROLE_PREFIX + role)));
        return authorities;
    }

    /** Role Nitrogen trong token, viết hoa, không tiền tố, không lặp. Keycloak là nguồn duy nhất của role. */
    public static Set<String> roles(Jwt jwt) {
        Set<String> roles = new LinkedHashSet<>();
        Map<String, Object> realmAccess = jwt.getClaimAsMap(REALM_ACCESS_CLAIM);
        if (realmAccess != null && realmAccess.get(ROLES_CLAIM) instanceof Collection<?> values) {
            values.forEach(value -> addRole(roles, value));
        }
        List<String> flat = jwt.getClaimAsStringList(ROLES_CLAIM);
        if (flat != null) {
            flat.forEach(value -> addRole(roles, value));
        }
        return roles;
    }

    private static void addRole(Set<String> roles, Object value) {
        if (value instanceof String role && !role.isBlank()) {
            String normalized = role.strip().toUpperCase(Locale.ROOT);
            if (KNOWN_ROLES.contains(normalized)) {
                roles.add(normalized);
            }
        }
    }
}
