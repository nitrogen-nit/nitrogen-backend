package nitrogen.testing.architecture.global;

import org.junit.jupiter.api.Test;
import nitrogen.testing.architecture.AbstractArchitectureTest;
import nitrogen.testing.architecture.rules.ArchitectureRules;

public abstract class PersistenceAccessTest extends AbstractArchitectureTest {

    @Test
    void entityManagerShouldOnlyBeUsedByCustomRepositoryImplementations() {
        ArchitectureRules.noEntityManagerOutsideCustomRepositoryImplementation(ROOT_PACKAGE)
                .check(productionClasses);
    }
}
