package vn.nitrogen.platform.security;

import java.security.Principal;

/**
 * Service gọi service bằng token client credentials, ví dụ {@code delivery-service}.
 *
 * <p>{@link NitrogenJwtAuthenticationConverter} tạo principal này khi token có
 * {@code nitrogen_principal_type=service}, {@code azp} nằm trong
 * {@code nitrogen.security.jwt.service-clients} và {@code aud} chứa một giá trị của
 * {@code service-audiences}. Không có {@code userId}, không có role người
 * dùng và không đi qua {@link AccountResolver}; quyền chỉ đến từ scope ({@code SCOPE_*}), ví
 * dụ {@code @InternalAccountReadEndpoint} cần {@code accounts:read}.
 *
 * @param clientId client id của service (claim {@code azp}), cũng là {@link #getName()}
 * @param issuer   claim {@code iss}
 * @param subject  claim {@code sub}: id của service account trong Keycloak
 */
public record NitrogenServicePrincipal(String clientId, String issuer, String subject) implements Principal {

    @Override
    public String getName() {
        return clientId;
    }
}
