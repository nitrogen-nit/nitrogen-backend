package nitrogen.testing.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Nền cho test gọi một service thật bằng HTTP và JWT ký thật, JWKS tải qua HTTP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test", "web"})
@Tag("docker")
@Tag("integration")
public abstract class AbstractTokenTest extends TestcontainersBase {

    protected static final TestTokenIssuer ISSUER = new TestTokenIssuer();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void resourceServer(DynamicPropertyRegistry registry) {
        registry.add("nitrogen.security.jwt.issuer-uri", () -> TestTokenIssuer.ISSUER);
        registry.add("nitrogen.security.jwt.jwk-set-uri", ISSUER::jwkSetUri);
        registry.add("nitrogen.security.jwt.audience", () -> "nitrogen-api");
        registry.add("nitrogen.security.jwt.user-clients", () -> "nitrogen-web");
        registry.add("nitrogen.security.jwt.service-clients", () -> "delivery-service");
    }

    /** Claim của access token người dùng hợp lệ, không có role. */
    protected static Map<String, Object> userClaims(String subject) {
        Instant now = Instant.now();
        Map<String, Object> claims = new HashMap<>();
        claims.put("iss", TestTokenIssuer.ISSUER);
        claims.put("sub", subject);
        claims.put("aud", List.of("nitrogen-api"));
        claims.put("azp", "nitrogen-web");
        claims.put("typ", "Bearer");
        claims.put("nitrogen_principal_type", "user");
        claims.put("iat", now.getEpochSecond());
        claims.put("exp", now.plusSeconds(300).getEpochSecond());
        claims.put("email", subject + "@example.test");
        claims.put("email_verified", true);
        claims.put("name", "Token Test");
        return claims;
    }

    protected HttpResponse<String> send(String method, String path, String token)
            throws IOException, InterruptedException {
        return send(method, path, token, "{}");
    }

    /**
     * @param token bearer token, {@code null} là không đăng nhập
     * @param body  JSON, bỏ qua với GET
     */
    protected HttpResponse<String> send(String method, String path, String token, String body)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, method.equals("GET")
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
