package vn.nitrogen.platform.security.access;

import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * API nội bộ đọc thông tin tài khoản, chỉ cho service khác gọi.
 *
 * <p>Yêu cầu principal là {@link vn.nitrogen.platform.security.NitrogenServicePrincipal}
 * (token client credentials của một client trong
 * {@code nitrogen.security.jwt.service-clients}, có audience nội bộ của service trong
 * {@code service-audiences}) và scope {@code accounts:read}. Token người
 * dùng, kể cả ADMIN, bị 403.
 *
 * <p>Meta-annotation của {@code @PreAuthorize}, chạy nhờ {@code @EnableMethodSecurity} trong
 * {@code SecurityConfig}. Chỉ gắn trên method. Mỗi endpoint gắn đúng một annotation quyền
 * (xem {@link PublicEndpoint}).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@PreAuthorize("""
        principal instanceof T(vn.nitrogen.platform.security.NitrogenServicePrincipal)
        and hasAuthority('SCOPE_accounts:read')
        """)
public @interface InternalAccountReadEndpoint {}
