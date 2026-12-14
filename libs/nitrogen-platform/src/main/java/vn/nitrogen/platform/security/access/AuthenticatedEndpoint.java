package vn.nitrogen.platform.security.access;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Mọi người dùng đã đăng nhập, ở mọi role; ví dụ học sinh làm việc với dữ liệu của chính
 * mình. Token của service không có authority {@code PRINCIPAL_USER} nên bị 403.
 *
 * <p>Quyền trên từng tài nguyên (chỉ chủ được đọc/sửa) kiểm thêm bằng {@link AccessPolicy}.
 *
 * <p>Meta-annotation của {@code @PreAuthorize("hasAuthority('PRINCIPAL_USER')")}, chạy nhờ
 * {@code @EnableMethodSecurity} trong {@code SecurityConfig}. Mỗi endpoint gắn đúng một
 * annotation quyền: {@link PublicEndpoint}, {@link AuthenticatedEndpoint},
 * {@link TeacherEndpoint}, {@link AdminEndpoint} hoặc {@link InternalAccountReadEndpoint}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAuthority('PRINCIPAL_USER')")
public @interface AuthenticatedEndpoint {
}
