package vn.nitrogen.platform.security.access;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Ai cũng gọi được, kể cả chưa đăng nhập (đăng ký, xác minh email, nội dung công khai).
 *
 * <p>Annotation này không tự mở URL: filter chain chặn trước bằng
 * {@code anyRequest().authenticated()}. URL tương ứng phải nằm trong
 * {@code nitrogen.security.public-post-endpoints}.
 *
 * <p>Meta-annotation của {@code @PreAuthorize("permitAll()")}, chạy nhờ
 * {@code @EnableMethodSecurity} trong {@code SecurityConfig}. Mỗi endpoint gắn đúng một
 * annotation quyền: {@link PublicEndpoint}, {@link AuthenticatedEndpoint},
 * {@link TeacherEndpoint}, {@link AdminEndpoint} hoặc {@link InternalAccountReadEndpoint}.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("permitAll()")
public @interface PublicEndpoint {
}
