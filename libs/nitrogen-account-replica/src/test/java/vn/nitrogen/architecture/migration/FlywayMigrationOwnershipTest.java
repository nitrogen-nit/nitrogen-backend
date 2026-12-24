package vn.nitrogen.architecture.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import nitrogen.testing.architecture.NitrogenModules;
import nitrogen.testing.architecture.rules.FlywayMigrationRules;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Migration của thư viện chạy trong database của nhiều service, nên chỉ được chạm schema {@code replica}. */
@Tag("architecture")
class FlywayMigrationOwnershipTest {

    @Test
    void migrationsOnlyTouchTheReplicaSchema() {
        assertThat(FlywayMigrationRules.validate(
                        Path.of("src/main/resources/db/migration"),
                        List.of("replica"),
                        NitrogenModules.BUSINESS_MODULE_NAMES,
                        Set.of()))
                .isEmpty();
    }
}
