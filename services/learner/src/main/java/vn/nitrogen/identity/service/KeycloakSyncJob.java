package vn.nitrogen.identity.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.nitrogen.identity.domain.KeycloakSyncStatus;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.repository.KeycloakSyncRepository;
import vn.nitrogen.identity.repository.KeycloakSyncRepository.Claim;
import vn.nitrogen.identity.repository.OAuthAccountRepository;

/**
 * Đưa trạng thái khoá sang Keycloak: khoá thì tắt user và kết thúc mọi phiên, mở thì bật lại.
 *
 * <p>Nitrogen đã chặn user ngay khi transaction khoá commit; job này chặn thêm ở nơi cấp token.
 * Lỗi tạm thời được thử lại không giới hạn số lần, nên restart hay Keycloak dừng lâu không mất việc.
 */
@Component
@Profile("web")
@ConditionalOnProperty("nitrogen.keycloak-admin.realm-url")
class KeycloakSyncJob {

    private static final Logger log = LoggerFactory.getLogger(KeycloakSyncJob.class);
    private static final int BATCH_SIZE = 5;
    /** Dài hơn tổng timeout của cả batch, để không replica nào nhận lại việc đang chạy. */
    private static final Duration LEASE = Duration.ofMinutes(2);
    private static final Duration MAX_DELAY = Duration.ofMinutes(5);
    private static final int ALERT_AFTER_ATTEMPTS = 5;

    private final KeycloakSyncRepository syncs;
    private final OAuthAccountRepository oauthAccounts;
    private final KeycloakAdminClient keycloak;

    KeycloakSyncJob(KeycloakSyncRepository syncs, OAuthAccountRepository oauthAccounts, KeycloakAdminClient keycloak) {
        this.syncs = syncs;
        this.oauthAccounts = oauthAccounts;
        this.keycloak = keycloak;
    }

    @Scheduled(fixedDelayString = "${nitrogen.keycloak-admin.sync-interval:PT5S}")
    void syncPending() {
        Instant now = Instant.now();
        syncs.claim(now, now.plus(LEASE), BATCH_SIZE).forEach(this::sync);
    }

    private void sync(Claim claim) {
        try {
            // Đọc sau khi nhận việc: luôn áp dụng trạng thái hiện tại, không phải trạng thái lúc yêu cầu.
            List<OAuthAccount> accounts =
                    oauthAccounts.findByUserIdAndProvider(claim.userId(), ProfileBootstrapService.PROVIDER);
            for (OAuthAccount account : accounts) {
                boolean blocked = account.getUser().isBlocked();
                keycloak.setEnabled(account.getProviderSubject(), !blocked);
                if (blocked) {
                    keycloak.logout(account.getProviderSubject());
                }
            }
            syncs.finish(claim, KeycloakSyncStatus.SUCCEEDED, Instant.now());
        } catch (KeycloakUserNotFoundException ex) {
            log.error("Keycloak has no user for account {}; status not synced", claim.userId());
            syncs.finish(claim, KeycloakSyncStatus.FAILED, Instant.now());
        } catch (RuntimeException ex) {
            retryLater(claim, ex);
        }
    }

    private void retryLater(Claim claim, RuntimeException cause) {
        int attempts = claim.attempts() + 1;
        Duration delay = delay(attempts);
        if (attempts >= ALERT_AFTER_ATTEMPTS) {
            log.error("Account {} still not synced to Keycloak after {} attempts, next in {}",
                    claim.userId(), attempts, delay, cause);
        } else {
            log.warn("Account {} not synced to Keycloak, next attempt in {}: {}",
                    claim.userId(), delay, cause.getMessage());
        }
        Instant now = Instant.now();
        syncs.retry(claim, now.plus(delay), now);
    }

    /** 5 s, 10 s, 20 s… tối đa 5 phút. */
    static Duration delay(int attempts) {
        Duration delay = Duration.ofSeconds(5L << Math.min(attempts - 1, 6));
        return delay.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : delay;
    }
}
