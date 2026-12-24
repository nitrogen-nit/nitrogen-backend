package nitrogen.testing.support;

import java.util.EnumSet;
import java.util.Set;

/**
 * Ma trận quyền theo nhóm endpoint: mỗi giá trị ứng với một annotation trong
 * {@code vn.nitrogen.platform.security.access} và liệt kê những người gọi được phép.
 *
 * <p>Viết độc lập với biểu thức {@code @PreAuthorize}, để sửa nhầm biểu thức thì test đỏ.
 */
public enum EndpointAccess {

    PUBLIC(EnumSet.allOf(Caller.class)),
    PROFILE_BOOTSTRAP(EnumSet.of(
            Caller.UNPROVISIONED, Caller.NO_ROLE, Caller.STUDENT, Caller.TEACHER, Caller.ADMIN)),
    AUTHENTICATED(EnumSet.of(Caller.NO_ROLE, Caller.STUDENT, Caller.TEACHER, Caller.ADMIN)),
    TEACHER(EnumSet.of(Caller.TEACHER, Caller.ADMIN)),
    ADMIN(EnumSet.of(Caller.ADMIN)),
    INTERNAL_ACCOUNT_READ(EnumSet.of(Caller.SERVICE));

    private final Set<Caller> allowed;

    EndpointAccess(Set<Caller> allowed) {
        this.allowed = allowed;
    }

    public boolean allows(Caller caller) {
        return allowed.contains(caller);
    }

    /** Các loại người gọi API. */
    public enum Caller {
        ANONYMOUS,
        /** Token hợp lệ nhưng chưa có hồ sơ Nitrogen. */
        UNPROVISIONED,
        /** Có hồ sơ, token không mang role nào. */
        NO_ROLE,
        STUDENT,
        TEACHER,
        ADMIN,
        /** Client credentials có scope {@code accounts:read}. */
        SERVICE,
        /** Client credentials không có scope. */
        SERVICE_WITHOUT_SCOPE;

        boolean isService() {
            return this == SERVICE || this == SERVICE_WITHOUT_SCOPE;
        }

        boolean hasProfile() {
            return this == NO_ROLE || this == STUDENT || this == TEACHER || this == ADMIN;
        }
    }
}
