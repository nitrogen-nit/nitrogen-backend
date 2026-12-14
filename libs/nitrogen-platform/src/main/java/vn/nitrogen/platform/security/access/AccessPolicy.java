package vn.nitrogen.platform.security.access;

import java.util.UUID;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;
import vn.nitrogen.platform.security.NitrogenPrincipal;

/**
 * Quyền của người gọi trên một loại tài nguyên, kiểm ở service layer sau khi đã load
 * tài nguyên. Annotation endpoint chỉ lọc theo role; "người này có được đụng vào bản
 * ghi này không" là việc của policy.
 *
 * <p>Mặc định: chủ sở hữu được đọc và sửa, {@code ADMIN} chỉ được đọc. Lớp con:
 * <ul>
 *   <li>ghi đè {@link #canRead} / {@link #canModify} để thêm người được phép, ví dụ
 *       giáo viên review bản nháp;</li>
 *   <li>ghi đè {@link #denied()} để trả 404 với tài nguyên riêng tư, không cho người
 *       khác dò id nào tồn tại.</li>
 * </ul>
 *
 * <pre>{@code
 * Draft draft = drafts.findById(id).orElseThrow(...);
 * draftPolicy.requireModify(principal, draft);
 * }</pre>
 *
 * @param <T> loại tài nguyên
 */
public abstract class AccessPolicy<T> {

    /** userId của chủ tài nguyên. */
    protected abstract UUID ownerOf(T resource);

    /** Mặc định: chủ hoặc {@code ADMIN}. */
    public boolean canRead(NitrogenPrincipal principal, T resource) {
        return isOwner(principal, resource) || principal.hasRole("ADMIN");
    }

    /** Mặc định: chỉ chủ. */
    public boolean canModify(NitrogenPrincipal principal, T resource) {
        return isOwner(principal, resource);
    }

    /** @throws BusinessException từ {@link #denied()} khi không được đọc */
    public final void requireRead(NitrogenPrincipal principal, T resource) {
        if (!canRead(principal, resource)) {
            throw denied();
        }
    }

    /** @throws BusinessException từ {@link #denied()} khi không được sửa */
    public final void requireModify(NitrogenPrincipal principal, T resource) {
        if (!canModify(principal, resource)) {
            throw denied();
        }
    }

    protected final boolean isOwner(NitrogenPrincipal principal, T resource) {
        return principal.userId().equals(ownerOf(resource));
    }

    /** Mặc định 403 {@code ACCESS_DENIED}; {@code GlobalExceptionHandler} đổi thành ProblemDetail. */
    protected BusinessException denied() {
        return new BusinessException(ErrorCode.ACCESS_DENIED, ErrorCode.ACCESS_DENIED.status(), "Access denied.");
    }
}
