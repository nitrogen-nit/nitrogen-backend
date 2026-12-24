package vn.nitrogen.replica.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * Bản sao trạng thái một tài khoản learner.
 *
 * @param sourceVersion {@code users.row_version} tại learner
 * @param verifiedAt    thời điểm gần nhất biết chắc trạng thái này đúng tại learner
 */
public record KnownUser(
        String issuer,
        String subject,
        UUID userId,
        String status,
        long sourceVersion,
        Instant verifiedAt) {

    private static final String ACTIVE = "ACTIVE";

    public boolean isActive() {
        return ACTIVE.equals(status);
    }
}
