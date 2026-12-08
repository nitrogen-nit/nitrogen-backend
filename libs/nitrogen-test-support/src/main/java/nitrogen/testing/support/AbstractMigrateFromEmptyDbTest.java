package nitrogen.testing.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.sql.DataSource;
import nitrogen.testing.architecture.NitrogenModules;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Flyway chạy sạch từ một database rỗng (§16.2.5) — phần dùng chung cho mọi service.
 *
 * <p>Đây là bài test rẻ nhất bắt được lỗi tốn kém nhất: migration chỉ chạy đúng
 * trên máy đã có schema cũ. Container luôn khởi động từ DB rỗng nên đường
 * "cài mới" được kiểm mỗi lần build.
 *
 * <p>Test cũng gián tiếp xác nhận {@code ddl-auto=validate} khớp: context không
 * lên được nếu Hibernate thấy mapping lệch với schema Flyway vừa tạo.
 *
 * <p>Mỗi service kế thừa lớp này (kèm {@code @SpringBootTest}) và thêm assertion
 * cho bảng của riêng mình. Database của service chỉ được chứa schema của service
 * đó cộng {@code integration} (ADR 0004).
 */
@Tag("docker")
@Tag("migration")
public abstract class AbstractMigrateFromEmptyDbTest extends TestcontainersBase {

    @Autowired
    private DataSource dataSource;

    /** Tên service trong {@link NitrogenModules#SERVICE_MODULES}, ví dụ {@code "practice-service"}. */
    protected abstract String serviceName();

    @Test
    void createsEverySchemaOwnedByTheService() throws Exception {
        assertThat(schemaNames())
                .containsAll(NitrogenModules.modulesOf(serviceName()))
                .contains("integration");
    }

    @Test
    void createsNoSchemaOwnedByAnotherService() throws Exception {
        List<String> foreignSchemas = NitrogenModules.BUSINESS_MODULE_NAMES.stream()
                .filter(module -> !module.equals("integration"))
                .filter(module -> !NitrogenModules.modulesOf(serviceName()).contains(module))
                .toList();

        assertThat(schemaNames()).doesNotContainAnyElementsOf(foreignSchemas);
    }

    @Test
    void createsIntegrationOutboxTables() throws Exception {
        assertThat(tableNames("integration")).contains("outbox_events", "processed_messages");
    }

    @Test
    void createsProcessedMessageConstraintAndRetentionIndex() throws Exception {
        assertThat(query("""
                SELECT conname
                FROM pg_constraint
                WHERE conrelid = 'integration.processed_messages'::regclass
                """)).contains(
                "processed_messages_pkey",
                "chk_processed_messages_consumer_name_not_blank");

        assertThat(query("""
                SELECT indexname
                FROM pg_indexes
                WHERE schemaname = 'integration'
                  AND tablename = 'processed_messages'
                """)).contains("ix_processed_messages_processed_at");
    }

    @Test
    void appliesFlywayMigrationsOnceAndInOrder() throws Exception {
        List<String> versions = query("""
                SELECT version
                FROM flyway_history.flyway_schema_history
                WHERE version IS NOT NULL
                ORDER BY installed_rank
                """);

        assertThat(versions)
                .isNotEmpty()
                .doesNotHaveDuplicates()
                .isSortedAccordingTo(Comparator.naturalOrder());
    }

    @Test
    void hasNoFailedFlywayMigration() throws Exception {
        assertThat(query("""
                SELECT script
                FROM flyway_history.flyway_schema_history
                WHERE success = false
                """)).isEmpty();
    }

    protected List<String> schemaNames() throws Exception {
        return query("SELECT schema_name FROM information_schema.schemata");
    }

    protected List<String> tableNames(String schema) throws Exception {
        List<String> values = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT table_name FROM information_schema.tables WHERE table_schema = ?")) {
            statement.setString(1, schema);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    values.add(rs.getString(1));
                }
            }
        }
        return values;
    }

    /** Chỉ dùng với SQL hằng viết trong test; giá trị thay đổi đi qua {@link #tableNames(String)}. */
    protected List<String> query(String sql) throws Exception {
        List<String> values = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery(sql)) {
            while (rs.next()) {
                values.add(rs.getString(1));
            }
        }
        return values;
    }
}
