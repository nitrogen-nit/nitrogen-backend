package vn.nitrogen.migration;

import nitrogen.testing.support.AbstractDatabaseRoleTest;

/**
 * Quyền database của authoring (NIT-156): Flyway chạy bằng authoring_owner, runtime
 * authoring_app không chạy được DDL và không vào được database của service khác.
 */
class DatabaseRoleTest extends AbstractDatabaseRoleTest {

    @Override
    protected String serviceName() {
        return "authoring";
    }
}
