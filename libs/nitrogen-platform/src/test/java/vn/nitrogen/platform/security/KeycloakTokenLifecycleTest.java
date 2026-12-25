package vn.nitrogen.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Vòng đời token với Keycloak thật và đúng realm của repo: TTL, refresh rotation, logout và xoay
 * khoá. Đăng nhập bằng Authorization Code + PKCE như {@code nitrogen-web}; token được kiểm bằng
 * decoder của production.
 */
@Tag("docker")
@Tag("integration")
@Testcontainers
class KeycloakTokenLifecycleTest {

    private static final String REDIRECT_URI = "http://localhost:5173/auth/callback";
    private static final String PASSWORD = "lifecycle-test";
    private static final String ADMIN = "test-admin";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();   // không tự theo redirect

    /** Cùng phiên bản với compose.local.yml. */
    @Container
    private static final GenericContainer<?> KEYCLOAK =
            new GenericContainer<>("quay.io/keycloak/keycloak:26.5.6")
                    .withCommand("start-dev", "--import-realm")
                    .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN)
                    .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", PASSWORD)
                    .withCopyFileToContainer(
                            MountableFile.forHostPath("../../infra/keycloak/realms/nitrogen-realm.json"),
                            "/opt/keycloak/data/import/nitrogen-realm.json")
                    .withCopyFileToContainer(
                            MountableFile.forHostPath("../../infra/keycloak/password-blacklists/common-passwords.txt"),
                            "/opt/keycloak/data/password-blacklists/common-passwords.txt")
                    .withExposedPorts(8080)
                    .waitingFor(Wait.forHttp("/realms/nitrogen").forPort(8080)
                            .withStartupTimeout(Duration.ofMinutes(3)));

    private static String base;
    private static String realm;

    @BeforeAll
    static void locateRealm() {
        base = "http://localhost:" + KEYCLOAK.getMappedPort(8080);
        realm = base + "/realms/nitrogen";
    }

    @Test
    void accessTokenLivesFiveMinutesAndIdTokenIsRejected() throws Exception {
        JsonNode tokens = login();

        Jwt access = decoder().decode(tokens.get("access_token").asString());

        assertThat(Duration.between(access.getIssuedAt(), access.getExpiresAt())).isEqualTo(Duration.ofMinutes(5));
        assertThat(access.getAudience()).contains("nitrogen-api");
        assertThat(access.getHeaders()).containsEntry("alg", "RS256");
        assertInvalid(decoder(), tokens.get("id_token").asString());
    }

    @Test
    void refreshTokenWorksOnceAndReuseIsRejected() throws Exception {
        String first = login().get("refresh_token").asString();

        HttpResponse<String> rotated = refresh(first);
        assertThat(rotated.statusCode()).isEqualTo(200);
        String second = JSON.readTree(rotated.body()).get("refresh_token").asString();
        assertThat(second).isNotEqualTo(first);

        assertInvalidGrant(refresh(first));
        // Dùng lại token cũ bị coi là lộ token: Keycloak huỷ luôn cả token mới.
        assertInvalidGrant(refresh(second));
    }

    @Test
    void logoutStopsRefreshButIssuedAccessTokenStaysValid() throws Exception {
        JsonNode tokens = login();
        String refreshToken = tokens.get("refresh_token").asString();

        HttpResponse<String> logout = postForm(realm + "/protocol/openid-connect/logout",
                Map.of("client_id", "nitrogen-web", "refresh_token", refreshToken), "");
        assertThat(logout.statusCode()).isEqualTo(204);

        assertInvalidGrant(refresh(refreshToken));
        assertThat(decoder().decode(tokens.get("access_token").asString())).isNotNull();
    }

    @Test
    void keyRotationHasTransitionWindow() throws Exception {
        JwtDecoder running = decoder();
        String oldToken = login().get("access_token").asString();
        String oldKid = running.decode(oldToken).getHeaders().get("kid").toString();

        // Khoá mới ưu tiên cao hơn: Keycloak ký bằng khoá mới nhưng vẫn công bố khoá cũ.
        String realmId = admin("GET", "/admin/realms/nitrogen", null).get("id").asString();
        admin("POST", "/admin/realms/nitrogen/components", """
                {"name":"rotated","providerId":"rsa-generated","providerType":"org.keycloak.keys.KeyProvider",
                 "parentId":"%s","config":{"priority":["500"],"enabled":["true"],"active":["true"],
                 "algorithm":["RS256"],"keySize":["2048"]}}""".formatted(realmId));

        String newToken = login().get("access_token").asString();
        assertThat(running.decode(newToken).getHeaders().get("kid")).isNotEqualTo(oldKid);
        assertThat(running.decode(oldToken)).isNotNull();

        // Hết cửa sổ chuyển tiếp: gỡ khoá cũ.
        String oldProvider = null;
        for (JsonNode key : admin("GET", "/admin/realms/nitrogen/keys", null).get("keys")) {
            if (oldKid.equals(key.get("kid").asString())) {
                oldProvider = key.get("providerId").asString();
            }
        }
        admin("DELETE", "/admin/realms/nitrogen/components/" + oldProvider, null);

        JwtDecoder reloaded = decoder();
        assertThat(reloaded.decode(newToken)).isNotNull();
        assertInvalid(reloaded, oldToken);
    }

    private static JwtDecoder decoder() {
        return new JwtDecoderConfig().nitrogenJwtDecoder(new NitrogenJwtProperties(
                realm, realm + "/protocol/openid-connect/certs", "nitrogen-api", "Bearer", "sub",
                null, null, null, false, false));
    }

    private static void assertInvalid(JwtDecoder decoder, String token) {
        assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(BadJwtException.class);
    }

    private static void assertInvalidGrant(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(response.body()).get("error").asString()).isEqualTo("invalid_grant");
    }

    private static HttpResponse<String> refresh(String refreshToken) throws Exception {
        return token(Map.of("grant_type", "refresh_token", "client_id", "nitrogen-web",
                "refresh_token", refreshToken));
    }

    /** Tạo người dùng mới rồi đăng nhập qua trang login của Keycloak. */
    private static JsonNode login() throws Exception {
        String username = "user-" + UUID.randomUUID();
        admin("POST", "/admin/realms/nitrogen/users", """
                {"username":"%1$s","email":"%1$s@example.test","emailVerified":true,"enabled":true,
                 "firstName":"Token","lastName":"Test",
                 "credentials":[{"type":"password","value":"%2$s","temporary":false}]}"""
                .formatted(username, PASSWORD));

        String verifier = UUID.randomUUID().toString() + UUID.randomUUID();
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        HttpResponse<String> page = HTTP.send(HttpRequest.newBuilder(URI.create(
                realm + "/protocol/openid-connect/auth?" + form(Map.of(
                        "client_id", "nitrogen-web", "response_type", "code", "scope", "openid",
                        "redirect_uri", REDIRECT_URI, "code_challenge", challenge,
                        "code_challenge_method", "S256")))).build(), HttpResponse.BodyHandlers.ofString());
        String cookies = page.headers().allValues("Set-Cookie").stream()
                .map(cookie -> cookie.substring(0, cookie.indexOf(';')))
                .collect(Collectors.joining("; "));
        String action = find("action=\"([^\"]+)\"", page.body()).replace("&amp;", "&");

        HttpResponse<String> submitted = postForm(action,
                Map.of("username", username, "password", PASSWORD), cookies);
        String location = submitted.headers().firstValue("Location").orElseThrow();
        assertThat(location).startsWith(REDIRECT_URI);

        HttpResponse<String> tokens = token(Map.of("grant_type", "authorization_code",
                "client_id", "nitrogen-web", "redirect_uri", REDIRECT_URI, "code_verifier", verifier,
                "code", URLDecoder.decode(find("[?&]code=([^&]+)", location), StandardCharsets.UTF_8)));
        assertThat(tokens.statusCode()).isEqualTo(200);
        return JSON.readTree(tokens.body());
    }

    private static HttpResponse<String> token(Map<String, String> parameters) throws Exception {
        return postForm(realm + "/protocol/openid-connect/token", parameters, "");
    }

    private static JsonNode admin(String method, String path, String body) throws Exception {
        String token = JSON.readTree(postForm(base + "/realms/master/protocol/openid-connect/token",
                Map.of("grant_type", "password", "client_id", "admin-cli",
                        "username", ADMIN, "password", PASSWORD), "").body()).get("access_token").asString();
        HttpResponse<String> response = HTTP.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as("%s %s: %s", method, path, response.body()).isBetween(200, 299);
        return response.body().isBlank() ? null : JSON.readTree(response.body());
    }

    private static HttpResponse<String> postForm(String uri, Map<String, String> parameters, String cookies)
            throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create(uri))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Cookie", cookies)
                .POST(HttpRequest.BodyPublishers.ofString(form(parameters)))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String form(Map<String, String> parameters) {
        return parameters.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private static String find(String regex, String text) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        assertThat(matcher.find()).as("Không thấy %s", regex).isTrue();
        return matcher.group(1);
    }
}
