package vn.nitrogen.migration;

import static org.assertj.core.api.Assertions.assertThat;

import nitrogen.testing.support.AbstractMigrateFromEmptyDbTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Flyway của authoring chạy sạch từ database rỗng. Phần chung (lịch sử Flyway,
 * outbox, không có schema của service khác) nằm ở lớp cha.
 */
@SpringBootTest
class MigrateFromEmptyDbTest extends AbstractMigrateFromEmptyDbTest {

    @Override
    protected String serviceName() {
        return "authoring";
    }

    @Test
    void createsCurriculumTables() throws Exception {
        assertThat(tableNames("curriculum"))
                .containsExactlyInAnyOrder("curricula", "curriculum_nodes");
    }

    @Test
    void createsCurriculumNodeConstraints() throws Exception {
        assertThat(query("""
                SELECT conname
                FROM pg_constraint
                WHERE conrelid = 'curriculum.curriculum_nodes'::regclass
                """)).contains(
                "uk_curriculum_nodes_code",
                "uk_curriculum_nodes_order",
                "fk_curriculum_nodes_curriculum",
                "fk_curriculum_nodes_parent",
                "chk_curriculum_nodes_type",
                "chk_curriculum_nodes_root",
                "chk_curriculum_nodes_grade",
                "chk_curriculum_nodes_order");
    }
}
