package vn.nitrogen.architecture;

import nitrogen.testing.architecture.global.CodingConventionTest;
import nitrogen.testing.architecture.global.LazyAssociationTest;
import nitrogen.testing.architecture.global.NoExternalCallInTransactionTest;
import nitrogen.testing.architecture.global.NoLombokDataOnEntityTest;
import nitrogen.testing.architecture.global.PersistenceAccessTest;
import nitrogen.testing.architecture.global.RestControllerConventionTest;
import nitrogen.testing.architecture.global.TransactionBoundaryTest;
import org.junit.jupiter.api.Nested;

/**
 * Luật kiến trúc toàn cục chạy trên class của thư viện nitrogen-platform (common, platform, integration).
 *
 * <p>Luật sống trong thư viện {@code nitrogen-test-support}; file này chỉ kích hoạt
 * chúng cho service. Thêm luật toàn cục mới ⇒ thêm một {@code @Nested} ở cả bốn service và ở đây.
 */
class GlobalArchitectureTest {

    @Nested
    class CodingConvention extends CodingConventionTest {
    }

    @Nested
    class LazyAssociation extends LazyAssociationTest {
    }

    @Nested
    class NoExternalCallInTransaction extends NoExternalCallInTransactionTest {
    }

    @Nested
    class NoLombokDataOnEntity extends NoLombokDataOnEntityTest {
    }

    @Nested
    class PersistenceAccess extends PersistenceAccessTest {
    }

    @Nested
    class RestControllerConvention extends RestControllerConventionTest {
    }

    @Nested
    class TransactionBoundary extends TransactionBoundaryTest {
    }
}
