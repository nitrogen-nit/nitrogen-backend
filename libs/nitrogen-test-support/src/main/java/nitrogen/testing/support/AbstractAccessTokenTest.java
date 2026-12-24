package nitrogen.testing.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import nitrogen.testing.support.TestTokenIssuer.Key;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Kiểm access token của một service thật: context đầy đủ, HTTP thật, JWKS tải qua HTTP.
 *
 * <p>Mỗi service kế thừa lớp này để cùng một bộ yêu cầu chạy trên cấu hình riêng của nó. Mỗi test
 * dùng khoá mới, nên token đầu tiên luôn buộc service tải lại JWKS.
 */
public abstract class AbstractAccessTokenTest extends AbstractTokenTest {

    private final String subject = UUID.randomUUID().toString();
    private Key key;

    /** Cho service biết tài khoản {@code (issuer, subject)} tồn tại và đang hoạt động. */
    protected void givenActiveAccount(String issuer, String subject) {
    }

    /** URL cần đăng nhập. Service chưa có endpoint thì dùng URL không tồn tại: qua xác thực là 404. */
    protected String protectedPath() {
        return "/api/v1/no-such-endpoint";
    }

    protected int statusWhenAuthenticated() {
        return 404;
    }

    @BeforeEach
    void publishFreshKey() {
        key = Key.generate();
        ISSUER.available(true);
        ISSUER.publish(key);
        givenActiveAccount(TestTokenIssuer.ISSUER, subject);
    }

    @Test
    void acceptsValidAccessToken() throws Exception {
        assertAccepted(key.sign(claims()));
    }

    static Stream<Arguments> invalidClaims() {
        return Stream.of(
                invalid("sai iss", claims -> claims.put("iss", "https://other.example.test/realms/nitrogen")),
                invalid("sai aud", claims -> claims.put("aud", List.of("account"))),
                invalid("không có aud", claims -> claims.remove("aud")),
                invalid("hết hạn", claims -> claims.put("exp", Instant.now().minusSeconds(90).getEpochSecond())),
                invalid("không có exp", claims -> claims.remove("exp")),
                invalid("chưa tới nbf", claims -> claims.put("nbf", Instant.now().plusSeconds(90).getEpochSecond())),
                // Mọi claim khác đều đúng: chỉ typ phân biệt ID token với access token.
                invalid("ID token", claims -> claims.put("typ", "ID")),
                invalid("refresh token", claims -> claims.put("typ", "Refresh")),
                invalid("client lạ", claims -> claims.put("azp", "other-client")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidClaims")
    void rejectsInvalidClaims(String name, Consumer<Map<String, Object>> change) throws Exception {
        Map<String, Object> claims = claims();
        change.accept(claims);

        assertUnauthorized(key.sign(claims));
    }

    @Test
    void rejectsWrongSignature() throws Exception {
        assertUnauthorized(Key.withKid(key.kid()).sign(claims()));
        assertUnauthorized(Key.generate().sign(claims()));
        assertUnauthorized(TestTokenIssuer.unsigned(claims()));
    }

    /** Khoá mới được công bố cạnh khoá cũ: token của cả hai đều dùng được, không cần restart. */
    @Test
    void acceptsOldAndNewKeysWhileBothArePublished() throws Exception {
        String oldToken = key.sign(claims());
        assertAccepted(oldToken);

        Key next = Key.generate();
        ISSUER.publish(next, key);

        assertAccepted(next.sign(claims()));
        assertAccepted(oldToken);
    }

    @Test
    void rejectsRetiredKeyOnceJwksIsReloaded() throws Exception {
        String oldToken = key.sign(claims());
        assertAccepted(oldToken);

        Key next = Key.generate();
        ISSUER.publish(next);
        assertAccepted(next.sign(claims()));   // kid mới buộc tải lại JWKS

        assertUnauthorized(oldToken);
    }

    /** JWKS không tải được: khoá đã cache vẫn dùng được, khoá chưa biết nhận 503 chứ không phải 401. */
    @Test
    void keepsWorkingWithCachedKeysWhileJwksIsDown() throws Exception {
        assertAccepted(key.sign(claims()));
        Key unseen = Key.generate();
        ISSUER.publish(key, unseen);
        ISSUER.available(false);

        assertAccepted(key.sign(claims()));
        HttpResponse<String> response = call(unseen.sign(claims()));
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(response.body()).contains("SERVICE_UNAVAILABLE");

        ISSUER.available(true);
        assertAccepted(unseen.sign(claims()));
    }

    private static Arguments invalid(String name, Consumer<Map<String, Object>> change) {
        return Arguments.of(name, change);
    }

    private Map<String, Object> claims() {
        return userClaims(subject);
    }

    private void assertAccepted(String token) throws Exception {
        assertThat(call(token).statusCode()).isEqualTo(statusWhenAuthenticated());
    }

    private void assertUnauthorized(String token) throws Exception {
        HttpResponse<String> response = call(token);
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("WWW-Authenticate").orElse("")).contains("invalid_token");
        assertThat(response.body()).contains("UNAUTHENTICATED");
    }

    private HttpResponse<String> call(String token) throws IOException, InterruptedException {
        return send("GET", protectedPath(), token);
    }
}
