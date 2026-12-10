package vn.nitrogen.migration;

import nitrogen.testing.support.AbstractDatabaseRoleTest;

/**
 * Quyền database của delivery (NIT-156): Flyway chạy bằng delivery_owner, runtime
 * delivery_app không chạy được DDL và không vào được database của service khác.
 */
class DatabaseRoleTest extends AbstractDatabaseRoleTest {

    @Override
    protected String serviceName() {
        return "delivery";
    }
}
