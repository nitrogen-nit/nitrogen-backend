package nitrogen.testing.architecture.global;

import org.junit.jupiter.api.Test;
import nitrogen.testing.architecture.AbstractArchitectureTest;
import nitrogen.testing.architecture.rules.ArchitectureRules;

public abstract class CodingConventionTest extends AbstractArchitectureTest {

    @Test
    void productionCodeShouldNotUseFieldInjection() {
        ArchitectureRules.noFieldInjection(ROOT_PACKAGE).check(productionClasses);
    }
}
