package vn.nitrogen.platform.security;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;

/**
 * Lấy user id của người gọi từ {@link Authentication} đã xác thực.
 *
 * <p>Mọi service ngoài Identity tin vào access token thay vì gọi Identity để hỏi
 * "user này còn tồn tại không" (ADR 0004). Với JWT resource server,
 * {@link Authentication#getName()} là claim {@code sub}, và Identity phát token với
 * {@code sub} là {@code identity.users.id}.
 */
public final class AuthenticatedUser {

    private AuthenticatedUser() {
    }

    public static UUID id(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw unauthenticated("Authentication is required.");
        }
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException ex) {
            throw unauthenticated("Token subject is not a user id.");
        }
    }

    private static BusinessException unauthenticated(String message) {
        return new BusinessException(ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.status(), message);
    }
}
