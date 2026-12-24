package vn.nitrogen;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import nitrogen.testing.support.AbstractEndpointAuthorizationTest;
import nitrogen.testing.support.EndpointAccess;
import nitrogen.testing.support.TestTokenIssuer;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class EndpointAuthorizationTest extends AbstractEndpointAuthorizationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Override
    protected Map<String, EndpointAccess> endpoints() {
        return Map.ofEntries(
                entry("POST /api/v1/auth/registrations", EndpointAccess.PUBLIC),
                entry("POST /api/v1/auth/email-verifications", EndpointAccess.PUBLIC),
                entry("GET /api/v1/me", EndpointAccess.PROFILE_BOOTSTRAP),
                entry("GET /api/v1/admin/users", EndpointAccess.ADMIN),
                entry("GET /api/v1/admin/users/{userId}", EndpointAccess.ADMIN),
                entry("POST /api/v1/admin/users/{userId}/lock", EndpointAccess.ADMIN),
                entry("POST /api/v1/admin/users/{userId}/unlock", EndpointAccess.ADMIN),
                entry("PUT /api/v1/admin/users/{userId}/roles/{role}", EndpointAccess.ADMIN),
                entry("DELETE /api/v1/admin/users/{userId}/roles/{role}", EndpointAccess.ADMIN),
                entry("GET /internal/v1/accounts", EndpointAccess.INTERNAL_ACCOUNT_READ),
                entry("GET /internal/v1/accounts/lookup", EndpointAccess.INTERNAL_ACCOUNT_READ));
    }

    @Override
    protected String path(String path) {
        return path.replace("{role}", "TEACHER");
    }

    @Override
    protected String body(String endpoint) {
        return endpoint.endsWith("lock") ? "{\"reason\":\"test\"}" : "{}";
    }

    @Override
    protected String query(String endpoint) {
        return endpoint.endsWith("/lookup") ? "?issuer=" + TestTokenIssuer.ISSUER + "&subject=unknown" : "";
    }

    /** Hồ sơ được tạo như thật: lần gọi {@code /me} đầu tiên. */
    @Override
    protected void givenActiveAccount(String issuer, String subject, String token) throws Exception {
        assertThat(send("GET", "/api/v1/me", token).statusCode()).isEqualTo(200);
    }

    @Override
    protected boolean acceptsServiceTokens() {
        return true;
    }

    @Override
    protected boolean acceptsUnprovisionedUsers() {
        return true;
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from integration.outbox_events");
        jdbc.update("delete from identity.oauth_accounts");
        jdbc.update("delete from identity.users");
    }
}
