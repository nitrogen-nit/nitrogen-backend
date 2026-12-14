package vn.nitrogen.platform.security.access;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Chỉ quản trị viên: quản lý tài khoản, cấu hình hệ thống.
 *
 * <p>Role đọc từ token qua {@code NitrogenJwtAuthenticationConverter}; thiếu role hoặc token
 * của service ⇒ 403.
 *
 * <p>Meta-annotation của
 * {@code @PreAuthorize("hasAuthority('PRINCIPAL_USER') and hasRole('ADMIN')")}, chạy nhờ
 * {@code @EnableMethodSecurity} trong {@code SecurityConfig}. Mỗi endpoint gắn đúng một
 * annotation quyền: {@link PublicEndpoint}, {@link AuthenticatedEndpoint},
 * {@link TeacherEndpoint}, {@link AdminEndpoint} hoặc {@link InternalAccountReadEndpoint}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAuthority('PRINCIPAL_USER') and hasRole('ADMIN')")
public @interface AdminEndpoint {
}
