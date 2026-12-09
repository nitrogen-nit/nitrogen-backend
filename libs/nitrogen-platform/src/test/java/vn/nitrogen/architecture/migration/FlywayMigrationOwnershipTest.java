package vn.nitrogen.architecture.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import nitrogen.testing.architecture.NitrogenModules;
import nitrogen.testing.architecture.rules.FlywayMigrationRules;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Migration của module {@code integration} đi kèm thư viện và chạy trong database
 * của mọi service, nên chỉ được chạm schema {@code integration}.
 */
@Tag("architecture")
class FlywayMigrationOwnershipTest {

    private static final Path MIGRATION_ROOT = Path.of("src/main/resources/db/migration");

    @Test
    void migrationsFollowModuleOwnershipConventions() {
        assertThat(FlywayMigrationRules.validate(
                        MIGRATION_ROOT,
                        List.of("integration"),
                        NitrogenModules.BUSINESS_MODULE_NAMES,
                        Set.of()))
                .isEmpty();
    }
}
