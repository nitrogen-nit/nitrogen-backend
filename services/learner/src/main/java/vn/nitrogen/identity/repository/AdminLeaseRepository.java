package vn.nitrogen.identity.repository;

import java.time.Duration;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Quyền độc chiếm có thời hạn cho thao tác quản trị tài khoản, dùng chung mọi replica.
 *
 * <p>Là lease chứ không phải khoá của transaction, vì trong lúc giữ phải gọi Keycloak (ADR 0003: không
 * gọi HTTP khi đang mở transaction). Dùng đồng hồ của database để không lệch giữa các replica.
 */
@Repository
public class AdminLeaseRepository {

    private final JdbcClient jdbc;

    public AdminLeaseRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean tryAcquire(UUID holder, Duration duration) {
        return jdbc.sql("""
                UPDATE identity.admin_lease
                SET holder = :holder, leased_until = clock_timestamp() + make_interval(secs => :seconds)
                WHERE leased_until <= clock_timestamp()
                """).param("holder", holder).param("seconds", duration.toSeconds()).update() == 1;
    }

    /** Gọi trong transaction ghi dữ liệu: giữ dòng lease tới khi commit nên không ai chen vào được. */
    public boolean confirm(UUID holder) {
        return jdbc.sql("""
                SELECT 1 FROM identity.admin_lease
                WHERE holder = :holder AND leased_until > clock_timestamp()
                FOR UPDATE
                """).param("holder", holder).query(Integer.class).optional().isPresent();
    }

    public void release(UUID holder) {
        jdbc.sql("UPDATE identity.admin_lease SET leased_until = '-infinity' WHERE holder = :holder")
                .param("holder", holder).update();
    }
}
