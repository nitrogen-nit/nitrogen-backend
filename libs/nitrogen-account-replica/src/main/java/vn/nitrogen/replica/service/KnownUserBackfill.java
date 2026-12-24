package vn.nitrogen.replica.service;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Chép toàn bộ tài khoản từ learner lúc khởi động và định kỳ để đối soát.
 *
 * <p>Lần chạy lỗi được thử lại sau một phút thay vì chờ hết chu kỳ: service thường khởi động cùng
 * lúc với learner và Keycloak, khi chúng chưa trả lời kịp.
 *
 * <p>Chạy lại, chạy dở hay chạy song song ở nhiều replica đều an toàn: từng dòng đi qua cùng quy
 * tắc version với event, nên snapshot cũ không ghi đè được trạng thái mới.
 */
@Component
@Profile("web")
@ConditionalOnProperty("nitrogen.learner.base-url")
@ConditionalOnProperty(name = "nitrogen.replica.backfill.enabled", havingValue = "true")
public class KnownUserBackfill {

    static final int PAGE_SIZE = 500;
    private static final Logger log = LoggerFactory.getLogger(KnownUserBackfill.class);

    private final LearnerAccountClient learner;
    private final KnownUserService users;
    private final Duration interval;
    private volatile Instant nextRun = Instant.MIN;

    public KnownUserBackfill(
            LearnerAccountClient learner,
            KnownUserService users,
            @Value("${nitrogen.replica.backfill.interval:PT6H}") Duration interval) {
        this.learner = learner;
        this.users = users;
        this.interval = interval;
    }

    @Scheduled(initialDelayString = "PT10S", fixedDelayString = "PT1M")
    void runWhenDue() {
        if (Instant.now().isBefore(nextRun)) {
            return;
        }
        try {
            log.info("Account backfill read {} accounts", run());
            nextRun = Instant.now().plus(interval);
        } catch (LearnerUnavailableException ex) {
            log.warn("Account backfill stopped and will start over in a minute", ex);
        }
    }

    /** @return số tài khoản đã đọc từ learner */
    public int run() {
        int read = 0;
        UUID cursor = null;
        do {
            LearnerAccountClient.Page page = learner.page(cursor, PAGE_SIZE);
            users.applyAll(page.users());
            read += page.users().size();
            cursor = page.nextCursor();
        } while (cursor != null);
        return read;
    }
}
