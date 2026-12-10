package vn.nitrogen.platform.security;

import java.util.UUID;

/**
 * Người dùng đã xác thực. Đọc bằng {@code @AuthenticationPrincipal NitrogenPrincipal}.
 *
 * <p>{@code userId} là nguồn duy nhất để biết "ai đang gọi" — không lấy từ
 * request body hay path.
 */
public record NitrogenPrincipal(UUID userId, String issuer, String subject) {
}
