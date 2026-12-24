package vn.nitrogen.replica.service;

import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import vn.nitrogen.platform.security.AccountResolver;
import vn.nitrogen.replica.domain.KnownUser;

/**
 * Nhận ra người gọi từ {@code replica.known_users}.
 *
 * <p>Chỉ hỏi learner khi chưa có bản sao, hoặc bản sao chưa được xác nhận lại trong
 * {@code nitrogen.replica.max-staleness}. Nhánh thứ hai giữ cam kết "bị khoá thì bị chặn trong
 * 5 phút" cả khi event khoá trễ, mất, hoặc worker đang dừng.
 *
 * <p>Learner không trả lời: người chưa rõ trạng thái nhận 503, người đã biết là bị khoá vẫn bị
 * từ chối. Không bao giờ cho qua bằng trạng thái ACTIVE quá hạn.
 */
@Component
public class KnownUserAccountResolver implements AccountResolver {

    private static final Logger log = LoggerFactory.getLogger(KnownUserAccountResolver.class);

    private final KnownUserService users;
    private final ObjectProvider<LearnerAccountClient> learner;
    private final ReplicaProperties properties;

    public KnownUserAccountResolver(
            KnownUserService users,
            ObjectProvider<LearnerAccountClient> learner,
            ReplicaProperties properties) {
        this.users = users;
        this.learner = learner;
        this.properties = properties;
    }

    @Override
    public Resolution resolve(Jwt jwt) {
        String issuer = jwt.getClaimAsString(JwtClaimNames.ISS);
        String subject = jwt.getSubject();
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()) {
            return new Unknown();
        }
        try {
            Optional<KnownUser> known = users.find(issuer, subject);
            return known.filter(this::isFresh)
                    .map(KnownUserAccountResolver::toResolution)
                    .orElseGet(() -> askLearner(issuer, subject, known));
        } catch (DataAccessException | TransactionException ex) {
            log.warn("Account replica is unavailable", ex);
            return new Unavailable();
        }
    }

    private boolean isFresh(KnownUser user) {
        return user.verifiedAt().plus(properties.maxStaleness()).isAfter(Instant.now());
    }

    private Resolution askLearner(String issuer, String subject, Optional<KnownUser> known) {
        LearnerAccountClient client = learner.getIfAvailable();
        try {
            if (client == null) {
                throw new LearnerUnavailableException("nitrogen.learner.base-url is not configured");
            }
            return client.lookup(issuer, subject)
                    .map(users::applyAndGet)
                    .map(KnownUserAccountResolver::toResolution)
                    .orElseGet(Unknown::new);
        } catch (LearnerUnavailableException ex) {
            log.warn("Cannot verify account state with learner: {}", ex.getMessage(), ex.getCause());
            return known.filter(user -> !user.isActive())
                    .map(KnownUserAccountResolver::toResolution)
                    .orElseGet(Unavailable::new);
        }
    }

    private static Resolution toResolution(KnownUser user) {
        return user.isActive() ? new Active(user.userId()) : new Inactive();
    }
}
