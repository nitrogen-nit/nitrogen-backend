package vn.nitrogen.platform.security;

import java.io.Serial;
import java.io.Serializable;
import java.util.Set;
import java.util.UUID;

/**
 * Người dùng đã xác thực. Đọc trong controller bằng
 * {@code @AuthenticationPrincipal NitrogenPrincipal}, ngoài controller bằng
 * {@link AuthenticatedUser#principal}.
 *
 * <p>Serializable vì {@link NitrogenAuthenticationToken} (một {@code Authentication}) giữ nó
 * làm field.
 *
 * <p>{@code userId} là nguồn duy nhất để biết "ai đang gọi" — không lấy từ request
 * body hay path.
 *
 * @param userId  user id Nitrogen, do {@link AccountResolver} trả về
 * @param issuer  claim {@code iss} của token
 * @param subject claim {@code sub} của token — id ở issuer, không phải {@code userId}
 * @param roles   role Nitrogen viết hoa, không tiền tố: {@code STUDENT}, {@code TEACHER},
 *                {@code ADMIN}
 */
public record NitrogenPrincipal(UUID userId, String issuer, String subject, Set<String> roles)
        implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public NitrogenPrincipal {
        roles = Set.copyOf(roles);
    }

    /** @param role tên role không tiền tố, ví dụ {@code "ADMIN"} */
    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
