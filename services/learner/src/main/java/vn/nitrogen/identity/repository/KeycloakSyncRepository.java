package vn.nitrogen.identity.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vn.nitrogen.identity.domain.KeycloakSyncStatus;

/** Hàng đợi {@code identity.keycloak_sync}. Mỗi method là một câu lệnh nên tự nguyên tử. */
@Repository
public class KeycloakSyncRepository {

    private final JdbcClient jdbc;

    public KeycloakSyncRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Một việc đã nhận; {@code revision} để biết trong lúc làm có yêu cầu mới hay không. */
    public record Claim(UUID userId, long revision, int attempts) {
    }

    /** Gọi trong transaction của thay đổi trạng thái. Giữ nguyên lease để không có hai lần gọi song song. */
    public void request(UUID userId, Instant now) {
        jdbc.sql("""
                INSERT INTO identity.keycloak_sync (user_id, status, next_attempt_at, requested_at, updated_at)
                VALUES (:userId, 'PENDING', :now, :now, :now)
                ON CONFLICT (user_id) DO UPDATE
                SET status = 'PENDING', revision = keycloak_sync.revision + 1, attempts = 0,
                    next_attempt_at = :now, requested_at = :now, updated_at = :now
                """).param("userId", userId).param("now", Timestamp.from(now)).update();
    }

    public List<Claim> claim(Instant now, Instant leasedUntil, int limit) {
        return jdbc.sql("""
                UPDATE identity.keycloak_sync
                SET leased_until = :leasedUntil, updated_at = :now
                WHERE user_id IN (
                    SELECT user_id FROM identity.keycloak_sync
                    WHERE status = 'PENDING' AND next_attempt_at <= :now
                      AND (leased_until IS NULL OR leased_until <= :now)
                    ORDER BY next_attempt_at
                    LIMIT :limit
                    FOR UPDATE SKIP LOCKED)
                RETURNING user_id, revision, attempts
                """)
                .param("now", Timestamp.from(now))
                .param("leasedUntil", Timestamp.from(leasedUntil))
                .param("limit", limit)
                .query((row, index) -> new Claim(
                        row.getObject("user_id", UUID.class), row.getLong("revision"), row.getInt("attempts")))
                .list();
    }

    /** Yêu cầu mới đến trong lúc làm thì giữ {@code PENDING} để làm lại với trạng thái mới. */
    public void finish(Claim claim, KeycloakSyncStatus result, Instant now) {
        jdbc.sql("""
                UPDATE identity.keycloak_sync
                SET status = CASE WHEN revision = :revision THEN :result ELSE status END,
                    leased_until = NULL, updated_at = :now
                WHERE user_id = :userId
                """)
                .param("revision", claim.revision())
                .param("result", result.name())
                .param("now", Timestamp.from(now))
                .param("userId", claim.userId())
                .update();
    }

    public void retry(Claim claim, Instant nextAttemptAt, Instant now) {
        jdbc.sql("""
                UPDATE identity.keycloak_sync
                SET attempts = CASE WHEN revision = :revision THEN attempts + 1 ELSE attempts END,
                    next_attempt_at = CASE WHEN revision = :revision THEN :nextAttemptAt ELSE next_attempt_at END,
                    leased_until = NULL, updated_at = :now
                WHERE user_id = :userId
                """)
                .param("revision", claim.revision())
                .param("nextAttemptAt", Timestamp.from(nextAttemptAt))
                .param("now", Timestamp.from(now))
                .param("userId", claim.userId())
                .update();
    }

    /** User chưa từng bị khoá thì không có trong kết quả. */
    public Map<UUID, KeycloakSyncStatus> statuses(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("SELECT user_id, status FROM identity.keycloak_sync WHERE user_id IN (:userIds)")
                .param("userIds", userIds)
                .query((row, index) -> Map.entry(
                        row.getObject("user_id", UUID.class), KeycloakSyncStatus.valueOf(row.getString("status"))))
                .list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }
}
