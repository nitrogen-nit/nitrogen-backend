package vn.nitrogen.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import nitrogen.testing.support.TestcontainersBase;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Nâng cấp một database authoring đang chạy, chưa có bảng curriculum, lên bản mới.
 *
 * <p>Bổ sung cho {@link MigrateFromEmptyDbTest}: test đó chỉ kiểm đường "cài mới".
 */
@Tag("migration")
class CurriculumUpgradeMigrationTest extends TestcontainersBase {

    private static final String DATABASE = "authoring_upgrade";

    /** Migration cuối cùng trong database authoring trước khi có bảng curriculum. */
    private static final String VERSION_BEFORE_CURRICULUM = "202610080900";

    @Test
    void addsCurriculumTablesAndKeepsExistingData() throws Exception {
        execute(POSTGRES.getDatabaseName(), "CREATE DATABASE " + DATABASE);

        flyway().target(VERSION_BEFORE_CURRICULUM).load().migrate();
        assertThat(count("SELECT count(*) FROM pg_tables WHERE schemaname = 'curriculum'")).isZero();
        execute(DATABASE, """
                INSERT INTO integration.processed_messages (consumer_name, message_id, processed_at)
                VALUES ('existing-consumer', gen_random_uuid(), now())
                """);

        Flyway latest = flyway().load();
        assertThat(latest.migrate().success).isTrue();

        assertThat(latest.info().pending()).isEmpty();
        assertThat(count("""
                SELECT count(*)
                FROM pg_tables
                WHERE schemaname = 'curriculum'
                  AND tablename IN ('curricula', 'curriculum_nodes')
                """)).isEqualTo(2);
        assertThat(count("""
                SELECT count(*)
                FROM integration.processed_messages
                WHERE consumer_name = 'existing-consumer'
                """)).isEqualTo(1);
    }

    private static FluentConfiguration flyway() {
        return Flyway.configure()
                .dataSource(jdbcUrl(DATABASE), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration")
                .schemas("flyway_history")
                .defaultSchema("flyway_history");
    }

    private static String jdbcUrl(String database) {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/" + database;
    }

    private static Connection connect(String database) throws SQLException {
        return DriverManager.getConnection(jdbcUrl(database), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static void execute(String database, String sql) throws SQLException {
        try (Connection connection = connect(database);
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static int count(String sql) throws SQLException {
        try (Connection connection = connect(DATABASE);
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
