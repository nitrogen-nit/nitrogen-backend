package vn.nitrogen.platform.security.access;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Giáo viên hoặc quản trị viên (role {@code TEACHER} hoặc {@code ADMIN}): soạn nội dung, xem
 * kết quả lớp. Token của service bị 403.
 *
 * <p>Role đọc từ token qua {@code NitrogenJwtAuthenticationConverter}; thiếu role ⇒ 403.
 *
 * <p>Meta-annotation của
 * {@code @PreAuthorize("hasAuthority('PRINCIPAL_USER') and hasAnyRole('TEACHER', 'ADMIN')")},
 * chạy nhờ {@code @EnableMethodSecurity} trong {@code SecurityConfig}. Mỗi endpoint gắn đúng một
 * annotation quyền: {@link PublicEndpoint}, {@link AuthenticatedEndpoint},
 * {@link TeacherEndpoint}, {@link AdminEndpoint} hoặc {@link InternalAccountReadEndpoint}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAuthority('PRINCIPAL_USER') and hasAnyRole('TEACHER', 'ADMIN')")
public @interface TeacherEndpoint {
}
