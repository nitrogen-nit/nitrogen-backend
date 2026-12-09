package nitrogen.testing.architecture.global;

import org.junit.jupiter.api.Test;
import nitrogen.testing.architecture.AbstractArchitectureTest;
import nitrogen.testing.architecture.rules.ArchitectureRules;

public abstract class TransactionBoundaryTest extends AbstractArchitectureTest {

    @Test
    void transactionalClassesShouldOnlyLiveInServicePackages() {
        ArchitectureRules.transactionalClassesShouldResideInServicePackage(ROOT_PACKAGE)
                .check(productionClasses);
    }

    @Test
    void transactionalMethodsShouldOnlyLiveInServicePackages() {
        ArchitectureRules.transactionalMethodsShouldResideInServicePackage(ROOT_PACKAGE)
                .check(productionClasses);
    }
}
