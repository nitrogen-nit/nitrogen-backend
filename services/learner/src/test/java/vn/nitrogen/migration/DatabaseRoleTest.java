package vn.nitrogen.migration;

import nitrogen.testing.support.AbstractDatabaseRoleTest;

/**
 * Quyền database của learner (NIT-156): Flyway chạy bằng learner_owner, runtime
 * learner_app không chạy được DDL và không vào được database của service khác.
 */
class DatabaseRoleTest extends AbstractDatabaseRoleTest {

    @Override
    protected String serviceName() {
        return "learner";
    }
}
