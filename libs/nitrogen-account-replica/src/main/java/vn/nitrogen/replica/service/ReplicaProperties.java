package vn.nitrogen.replica.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** @param maxStaleness tuổi tối đa của một trạng thái trước khi phải hỏi lại learner */
@ConfigurationProperties("nitrogen.replica")
public record ReplicaProperties(@DefaultValue("PT4M") Duration maxStaleness) {

    /** Cam kết: tài khoản bị khoá phải bị chặn trong khoảng này. */
    static final Duration LOCK_DEADLINE = Duration.ofMinutes(5);

    public ReplicaProperties {
        if (!maxStaleness.isPositive() || maxStaleness.compareTo(LOCK_DEADLINE) > 0) {
            throw new IllegalArgumentException(
                    "nitrogen.replica.max-staleness must be positive and at most " + LOCK_DEADLINE);
        }
    }
}
