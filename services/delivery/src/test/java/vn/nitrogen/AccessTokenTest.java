package vn.nitrogen;

import java.time.Duration;
import java.util.UUID;
import nitrogen.testing.support.AbstractAccessTokenTest;
import nitrogen.testing.support.AbstractAccountReplicaTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AccessTokenTest extends AbstractAccessTokenTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Override
    protected void givenActiveAccount(String issuer, String subject) {
        AbstractAccountReplicaTest.insertKnownUser(jdbc, issuer, subject, UUID.randomUUID(), Duration.ZERO);
    }

    @Override
    protected String protectedPath() {
        return "/api/v1/practice-attempts";
    }

    @Override
    protected int statusWhenAuthenticated() {
        return 200;
    }
}
