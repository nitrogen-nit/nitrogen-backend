package vn.nitrogen.architecture.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Set;
import nitrogen.testing.architecture.NitrogenModules;
import nitrogen.testing.architecture.rules.FlywayMigrationRules;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Migration của authoring-service chỉ được tạo và ghi schema của chính service.
 *
 * <p>Không có tham chiếu cross-schema nào được duyệt: mỗi service một database,
 * nên {@code REFERENCES <schema của service khác>} sẽ hỏng ngay khi migrate (ADR 0004).
 */
@Tag("architecture")
class FlywayMigrationOwnershipTest {

    private static final Path MIGRATION_ROOT = Path.of("src/main/resources/db/migration");

    @Test
    void migrationsFollowModuleOwnershipConventions() {
        assertThat(FlywayMigrationRules.validate(
                        MIGRATION_ROOT,
                        NitrogenModules.modulesOf("authoring-service"),
                        NitrogenModules.BUSINESS_MODULE_NAMES,
                        Set.of()))
                .isEmpty();
    }
}
