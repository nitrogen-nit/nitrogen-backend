package vn.nitrogen;

import nitrogen.testing.support.AbstractAccountReplicaTest;

class AccountReplicaTest extends AbstractAccountReplicaTest {

    @Override
    protected String serviceName() {
        return "notification";
    }
}
