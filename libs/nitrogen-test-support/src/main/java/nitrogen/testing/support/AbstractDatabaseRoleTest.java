package nitrogen.testing.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import nitrogen.testing.architecture.NitrogenModules;
import org.assertj.core.api.SoftAssertions;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * Quyền database của một service: database và role tạo bởi
 * {@code scripts/postgres-init/01-create-service-databases.sh}.
 *
 * <ul>
 *   <li>Flyway chạy bằng {@code <service>_owner}; mọi schema và bảng thuộc owner.</li>
 *   <li>{@code <service>_app} đọc/ghi dữ liệu nhưng không chạy được DDL.</li>
 *   <li>Role của service không CONNECT được database của service khác.</li>
 * </ul>
 *
 * <p>Dùng một container PostgreSQL riêng, khởi tạo bằng đúng script local, không
 * dùng {@link TestcontainersBase} (container đó chạy bằng superuser). Mỗi service
 * kế thừa lớp này và khai báo {@link #serviceName()}.
 */
@Tag("docker")
@Tag("migration")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class AbstractDatabaseRoleTest {

    static final String INIT_SCRIPT = "scripts/postgres-init/01-create-service-databases.sh";

    /** Khác mặc định "nitrogen" để kiểm script đọc mật khẩu từ biến môi trường. */
    private static final String ROLE_PASSWORD = "role-test-password";

    /** SQLState {@code insufficient_privilege} của PostgreSQL. */
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    /** Script init phải chạy được trong container: chế độ rwxr-xr-x. */
    private static final int INIT_SCRIPT_MODE = 0_755;

    /**
     * Khởi tạo ngay tại field (không trong method) để vòng đời rõ ràng: start trong
     * {@link #startDatabaseAndMigrateAsOwner()}, stop trong {@link #stopDatabase()}.
     */
    private final PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:18-alpine"))
                    .withDatabaseName("nitrogen")
                    .withUsername("nitrogen")
                    .withPassword("nitrogen")
                    .withEnv("NITROGEN_SERVICE_DB_PASSWORD", ROLE_PASSWORD)
                    .withCopyFileToContainer(
                            MountableFile.forHostPath(initScript(), INIT_SCRIPT_MODE),
                            "/docker-entrypoint-initdb.d/01-create-service-databases.sh");

    /** Tên service trong {@link NitrogenModules#SERVICE_MODULES}, ví dụ {@code "delivery"}. */
    protected abstract String serviceName();

    @BeforeAll
    void startDatabaseAndMigrateAsOwner() throws Exception {
        postgres.start();

        MigrateResult result = Flyway.configure()
                .dataSource(jdbcUrl(database()), owner(), ROLE_PASSWORD)
                .locations("classpath:db/migration")
                .schemas("flyway_history")
                .defaultSchema("flyway_history")
                .load()
                .migrate();
        assertThat(result.success).isTrue();

        // Bảng owner tạo SAU migration: kiểm default privileges áp cho migration về sau.
        try (Connection connection = connect(database(), owner());
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA role_probe");
            statement.execute("""
                    CREATE TABLE role_probe.items (
                        id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                        name TEXT NOT NULL
                    )
                    """);
        }
    }

    @AfterAll
    void stopDatabase() {
        postgres.stop();
    }

    @Test
    void ownerRoleOwnsEverySchemaAndTableOfTheService() throws Exception {
        assertThat(queryAsOwner("""
                SELECT n.nspname || '.' || c.relname
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE c.relkind IN ('r', 'p', 'S')
                  AND n.nspname NOT IN ('pg_catalog', 'information_schema')
                  AND n.nspname NOT LIKE 'pg_toast%'
                  AND pg_get_userbyid(c.relowner) <> ?::name
                """, owner())).isEmpty();
        assertThat(queryAsOwner("""
                SELECT nspname
                FROM pg_namespace
                WHERE nspname NOT IN ('pg_catalog', 'information_schema', 'public')
                  AND nspname NOT LIKE 'pg_%'
                  AND pg_get_userbyid(nspowner) <> ?::name
                """, owner())).isEmpty();
    }

    @Test
    void appRoleCanReadAndWriteEveryTableAndSequence() throws Exception {
        assertThat(queryAsOwner("""
                SELECT n.nspname || '.' || c.relname
                FROM pg_class c
                JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname NOT IN ('pg_catalog', 'information_schema')
                  AND n.nspname NOT LIKE 'pg_toast%'
                  AND ((c.relkind IN ('r', 'p')
                        AND NOT has_table_privilege(?::name, c.oid, 'SELECT,INSERT,UPDATE,DELETE'))
                    OR (c.relkind = 'S'
                        AND NOT has_sequence_privilege(?::name, c.oid, 'USAGE,SELECT')))
                """, app())).isEmpty();
    }

    @Test
    void appRoleCanRunDmlOnTablesCreatedByLaterMigrations() throws Exception {
        try (Connection connection = connect(database(), app());
                Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO role_probe.items (name) VALUES ('probe')");
            statement.executeUpdate("UPDATE role_probe.items SET name = 'probe-2'");
            try (ResultSet rs = statement.executeQuery("SELECT count(*) FROM role_probe.items")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
            statement.executeUpdate("DELETE FROM role_probe.items");
        }
    }

    @Test
    void appRoleCannotRunDdl() throws Exception {
        SoftAssertions softly = new SoftAssertions();
        try (Connection connection = connect(database(), app())) {
            for (String ddl : List.of(
                    "CREATE SCHEMA app_owned",
                    "CREATE TABLE public.app_owned (id INT)",
                    "CREATE TABLE role_probe.app_owned (id INT)",
                    "ALTER TABLE role_probe.items ADD COLUMN extra INT",
                    "CREATE INDEX ix_app_owned ON role_probe.items (name)",
                    "TRUNCATE role_probe.items",
                    "DROP TABLE role_probe.items",
                    "DROP TABLE flyway_history.flyway_schema_history")) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute(ddl);
                    softly.fail("%s must not run DDL: %s", app(), ddl);
                } catch (SQLException e) {
                    softly.assertThat(e.getSQLState()).as(ddl).isEqualTo(INSUFFICIENT_PRIVILEGE);
                }
            }
        }
        softly.assertAll();
    }

    @Test
    void serviceRolesCannotConnectToAnotherServiceDatabase() {
        List<String> foreignDatabases = new ArrayList<>();
        NitrogenModules.SERVICE_MODULES.keySet().stream()
                .filter(service -> !service.equals(serviceName()))
                .map(service -> service + "_db")
                .forEach(foreignDatabases::add);
        foreignDatabases.add("keycloak_db");

        for (String foreignDatabase : foreignDatabases) {
            for (String role : List.of(app(), owner())) {
                assertThatThrownBy(() -> connect(foreignDatabase, role).close())
                        .as("%s connecting to %s", role, foreignDatabase)
                        .isInstanceOf(SQLException.class)
                        .extracting(e -> ((SQLException) e).getSQLState())
                        .isEqualTo(INSUFFICIENT_PRIVILEGE);
            }
        }
    }

    @Test
    void otherServiceRolesCannotConnectToThisDatabase() {
        NitrogenModules.SERVICE_MODULES.keySet().stream()
                .filter(service -> !service.equals(serviceName()))
                .forEach(service -> assertThatThrownBy(() -> connect(database(), service + "_app").close())
                        .as("%s_app connecting to %s", service, database())
                        .isInstanceOf(SQLException.class)
                        .extracting(e -> ((SQLException) e).getSQLState())
                        .isEqualTo(INSUFFICIENT_PRIVILEGE));
    }

    private String database() {
        return serviceName() + "_db";
    }

    private String owner() {
        return serviceName() + "_owner";
    }

    private String app() {
        return serviceName() + "_app";
    }

    private String jdbcUrl(String database) {
        return "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(5432) + "/" + database;
    }

    private Connection connect(String database, String role) throws SQLException {
        return DriverManager.getConnection(jdbcUrl(database), role, ROLE_PASSWORD);
    }

    /** Chạy bằng role owner. SQL hằng viết trong test; mỗi {@code ?} nhận {@code parameter}. */
    private List<String> queryAsOwner(String sql, String parameter) throws SQLException {
        List<String> values = new ArrayList<>();
        try (Connection connection = connect(database(), owner());
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 1; i <= statement.getParameterMetaData().getParameterCount(); i++) {
                statement.setString(i, parameter);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    values.add(rs.getString(1));
                }
            }
        }
        return values;
    }

    /** Tìm script từ thư mục module đi ngược lên gốc repo. */
    static Path initScript() {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            Path candidate = dir.resolve(INIT_SCRIPT);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException("Không tìm thấy " + INIT_SCRIPT + " từ " + Path.of("").toAbsolutePath());
    }
}
