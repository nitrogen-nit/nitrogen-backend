package vn.nitrogen.platform.security.access;

import java.lang.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Người dùng đã đăng nhập, kể cả chưa có hồ sơ Nitrogen: chỉ dành cho API tạo hồ sơ.
 *
 * <p>Token của service bị 403. Mỗi endpoint gắn đúng một annotation quyền (xem {@link PublicEndpoint}).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAnyAuthority('PRINCIPAL_USER', 'PRINCIPAL_UNPROVISIONED')")
public @interface ProfileBootstrapEndpoint {
}
