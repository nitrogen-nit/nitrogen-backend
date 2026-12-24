package nitrogen.testing.architecture.global;

import org.junit.jupiter.api.Test;
import nitrogen.testing.architecture.AbstractArchitectureTest;
import nitrogen.testing.architecture.rules.ArchitectureRules;

public abstract class RestControllerConventionTest extends AbstractArchitectureTest {

    @Test
    void restControllersShouldBeStateless() {
        ArchitectureRules.restControllersShouldBeStateless().check(productionClasses);
    }

    @Test
    void restControllersShouldNotUseRepositoriesOrEntityManager() {
        ArchitectureRules.restControllersShouldNotDependOnRepositoriesOrEntityManagers()
                .check(productionClasses);
    }

    @Test
    void restControllerSignaturesShouldUseDtosInsteadOfEntities() {
        ArchitectureRules.restControllerMethodsShouldNotExposeEntities(ROOT_PACKAGE)
                .check(productionClasses);
    }

    @Test
    void endpointsShouldDeclareExactlyOneAccessAnnotation() {
        ArchitectureRules.endpointsShouldDeclareExactlyOneAccessAnnotation(ROOT_PACKAGE + ".platform.security.access")
                .check(productionClasses);
    }
}
