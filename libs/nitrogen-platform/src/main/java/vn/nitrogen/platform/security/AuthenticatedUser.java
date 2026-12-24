package vn.nitrogen.platform.security;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;

/**
 * Lấy người gọi từ {@link Authentication} đã xác thực, cho code không nhận được
 * {@code @AuthenticationPrincipal NitrogenPrincipal} trực tiếp.
 *
 * <p>Request của người dùng đi qua JWT resource server mang
 * {@link NitrogenAuthenticationToken}: principal là {@link NitrogenPrincipal},
 * {@code getName()} là {@code userId} do {@link AccountResolver} trả về sau khi đã kiểm trạng
 * thái tài khoản. Request của service mang {@link NitrogenServicePrincipal}, không có user id:
 * cả {@link #principal} và {@link #id} đều ném {@code UNAUTHENTICATED}.
 */
public final class AuthenticatedUser {

    private AuthenticatedUser() {
    }

    /**
     * Principal đầy đủ (userId + role).
     *
     * @throws BusinessException {@code UNAUTHENTICATED} khi chưa xác thực, hoặc khi
     *         {@link Authentication} không đến từ {@link NitrogenJwtAuthenticationConverter}
     */
    public static NitrogenPrincipal principal(Authentication authentication) {
        requireAuthenticated(authentication);
        if (authentication.getPrincipal() instanceof NitrogenPrincipal principal) {
            return principal;
        }
        throw unauthenticated("Request is not authenticated with a Nitrogen access token.");
    }

    /**
     * User id của người gọi.
     *
     * <p>Với {@link NitrogenAuthenticationToken} trả {@link NitrogenPrincipal#userId()}.
     * {@link Authentication} khác (ví dụ test dựng token theo cách cũ) được chấp nhận khi
     * {@code getName()} là một UUID, để code đang gọi hàm này không phải sửa.
     *
     * @throws BusinessException {@code UNAUTHENTICATED} khi chưa xác thực hoặc không đọc
     *         được user id
     */
    public static UUID id(Authentication authentication) {
        requireAuthenticated(authentication);
        if (authentication.getPrincipal() instanceof NitrogenPrincipal principal) {
            return principal.userId();
        }
        // getName() của token này là sub của Keycloak, thường cũng là UUID: không được coi là user id.
        if (authentication.getPrincipal() instanceof NitrogenUnprovisionedPrincipal) {
            throw unauthenticated("The caller has no Nitrogen profile yet.");
        }
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException ex) {
            throw unauthenticated("Token subject is not a user id.");
        }
    }

    private static void requireAuthenticated(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw unauthenticated("Authentication is required.");
        }
    }

    private static BusinessException unauthenticated(String message) {
        return new BusinessException(ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.status(), message);
    }
}
