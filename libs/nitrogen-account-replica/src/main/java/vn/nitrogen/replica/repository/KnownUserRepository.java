package vn.nitrogen.replica.repository;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.nitrogen.replica.domain.KnownUser;

@Repository
public class KnownUserRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public KnownUserRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<KnownUser> find(String issuer, String subject) {
        return jdbc.query("""
                SELECT issuer, subject, user_id, status, source_version, verified_at
                FROM replica.known_users
                WHERE issuer = :issuer AND subject = :subject
                """,
                Map.of("issuer", issuer, "subject", subject),
                (rs, rowNum) -> new KnownUser(
                        rs.getString("issuer"),
                        rs.getString("subject"),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("status"),
                        rs.getLong("source_version"),
                        rs.getObject("verified_at", OffsetDateTime.class).toInstant()))
                .stream()
                .findFirst();
    }

    /**
     * Ghi nếu mới hơn bản đang có: version lớn hơn, hoặc cùng version nhưng được đọc từ learner
     * sau. Điều kiện nằm trong câu lệnh nên đúng cả khi hai nguồn ghi đồng thời.
     *
     * @return {@code false} khi bản đang có mới hơn hoặc bằng
     */
    public boolean upsertIfNewer(KnownUser user) {
        return jdbc.update("""
                INSERT INTO replica.known_users AS current (
                    issuer, subject, user_id, status, source_version, verified_at, updated_at
                )
                VALUES (
                    :issuer, :subject, :userId, :status, :sourceVersion, :verifiedAt, CURRENT_TIMESTAMP
                )
                ON CONFLICT (issuer, subject) DO UPDATE
                SET user_id = EXCLUDED.user_id,
                    status = EXCLUDED.status,
                    source_version = EXCLUDED.source_version,
                    verified_at = GREATEST(current.verified_at, EXCLUDED.verified_at),
                    updated_at = CURRENT_TIMESTAMP
                WHERE EXCLUDED.source_version > current.source_version
                   OR (EXCLUDED.source_version = current.source_version
                       AND EXCLUDED.verified_at > current.verified_at)
                """, new MapSqlParameterSource()
                .addValue("issuer", user.issuer())
                .addValue("subject", user.subject())
                .addValue("userId", user.userId())
                .addValue("status", user.status())
                .addValue("sourceVersion", user.sourceVersion())
                .addValue("verifiedAt", user.verifiedAt().atOffset(ZoneOffset.UTC))) == 1;
    }
}
