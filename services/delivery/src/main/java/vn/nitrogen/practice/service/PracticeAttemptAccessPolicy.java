package vn.nitrogen.practice.service;

import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;
import vn.nitrogen.platform.security.NitrogenPrincipal;
import vn.nitrogen.platform.security.access.AccessPolicy;
import vn.nitrogen.practice.domain.PracticeAttempt;

/**
 * Lượt làm bài là dữ liệu riêng của học sinh: chỉ chủ được đọc, {@code ADMIN} cũng không. Người khác
 * nhận 404 giống hệt id không tồn tại, nên không dò được id nào có thật.
 */
@Component
@Profile("core")
class PracticeAttemptAccessPolicy extends AccessPolicy<PracticeAttempt> {

    @Override
    protected UUID ownerOf(PracticeAttempt attempt) {
        return attempt.getUserId();
    }

    @Override
    public boolean canRead(NitrogenPrincipal principal, PracticeAttempt attempt) {
        return isOwner(principal, attempt);
    }

    @Override
    protected BusinessException denied() {
        return notFound();
    }

    static BusinessException notFound() {
        return new BusinessException(
                ErrorCode.ATTEMPT_NOT_FOUND,
                ErrorCode.ATTEMPT_NOT_FOUND.status(),
                "Attempt was not found.");
    }
}
