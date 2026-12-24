package vn.nitrogen;

import nitrogen.testing.support.AbstractAccessTokenTest;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AccessTokenTest extends AbstractAccessTokenTest {

    @Autowired
    private JdbcTemplate jdbc;

    /** Lần gọi đầu tự tạo hồ sơ, nên không cần chuẩn bị tài khoản. */
    @Override
    protected String protectedPath() {
        return "/api/v1/me";
    }

    @Override
    protected int statusWhenAuthenticated() {
        return 200;
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from integration.outbox_events");
        jdbc.update("delete from identity.oauth_accounts");
        jdbc.update("delete from identity.users");
    }
}
