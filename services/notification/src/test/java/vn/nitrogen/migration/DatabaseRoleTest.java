package vn.nitrogen.migration;

import nitrogen.testing.support.AbstractDatabaseRoleTest;

/**
 * Quyền database của notification (NIT-156): Flyway chạy bằng notification_owner, runtime
 * notification_app không chạy được DDL và không vào được database của service khác.
 */
class DatabaseRoleTest extends AbstractDatabaseRoleTest {

    @Override
    protected String serviceName() {
        return "notification";
    }
}
