package vn.nitrogen.platform.security;

import java.util.Optional;
import java.util.UUID;

/**
 * Ánh xạ danh tính ở issuer ({@code iss}, {@code sub}) sang user Nitrogen.
 *
 * <p>Platform chỉ khai báo cổng này; identity hiện thực nó. Nhờ vậy security
 * không phụ thuộc module nghiệp vụ, và {@code sub} không bao giờ bị coi là
 * {@code users.id} — đổi issuer (vd. sang Keycloak) không đổi id của ai.
 */
public interface AccountResolver {

    /** Rỗng khi chưa liên kết hoặc tài khoản không còn {@code ACTIVE}. */
    Optional<UUID> resolveActiveUserId(String issuer, String subject);
}
