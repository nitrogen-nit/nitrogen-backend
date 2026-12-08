package vn.nitrogen.architecture.administration;

import org.junit.jupiter.api.Nested;
import nitrogen.testing.architecture.module.AbstractModuleAccessTest;
import nitrogen.testing.architecture.module.AbstractModuleEntityTest;
import nitrogen.testing.architecture.module.AbstractModuleLayerTest;
import nitrogen.testing.architecture.module.AbstractModuleRepositoryTest;
import nitrogen.testing.architecture.module.AbstractModuleServiceTest;
import nitrogen.testing.architecture.module.AbstractModuleWebTest;

/**
 * Toàn bộ luật kiến trúc áp cho module {@code administration}.
 *
 * <p>File này cố ý không chứa luật nào: luật sống trong các
 * {@code AbstractModule*Test}. Thêm module mới ⇒ copy file này, đổi tên package.
 * Thêm luật mới ⇒ sửa một chỗ, 12 module chịu ngay.
 */
class AdministrationArchitectureTest {

    private static final String MODULE_PACKAGE = "vn.nitrogen.administration";

    @Nested
    class Access extends AbstractModuleAccessTest {
        @Override
        public String getModulePackage() {
            return MODULE_PACKAGE;
        }
    }

    @Nested
    class Repository extends AbstractModuleRepositoryTest {
        @Override
        public String getModulePackage() {
            return MODULE_PACKAGE;
        }
    }

    @Nested
    class Web extends AbstractModuleWebTest {
        @Override
        public String getModulePackage() {
            return MODULE_PACKAGE;
        }
    }

    @Nested
    class Service extends AbstractModuleServiceTest {
        @Override
        public String getModulePackage() {
            return MODULE_PACKAGE;
        }
    }

    @Nested
    class Layer extends AbstractModuleLayerTest {
        @Override
        public String getModulePackage() {
            return MODULE_PACKAGE;
        }
    }

    @Nested
    class Entity extends AbstractModuleEntityTest {
        @Override
        public String getModulePackage() {
            return MODULE_PACKAGE;
        }
    }
}
