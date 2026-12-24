package nitrogen.testing.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Stream;
import nitrogen.testing.support.EndpointAccess.Caller;
import nitrogen.testing.support.TestTokenIssuer.Key;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Mọi endpoint của service, gọi bằng mọi loại người gọi: được phép hay bị từ chối đúng như
 * {@link EndpointAccess} đã khai trong {@link #endpoints()}.
 *
 * <p>Danh sách khai được so với endpoint Spring thật sự đăng ký, nên thêm API mà quên khai quyền
 * thì test đỏ. Quyền trên từng bản ghi (chủ, reviewer) kiểm ở test của module.
 */
public abstract class AbstractEndpointAuthorizationTest extends AbstractTokenTest {

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    /** Khoá dạng {@code "GET /api/v1/things/{id}"}. */
    protected abstract Map<String, EndpointAccess> endpoints();

    /**
     * Tạo tài khoản đang hoạt động cho {@code (issuer, subject)}.
     *
     * @param token access token của chính tài khoản đó
     */
    protected abstract void givenActiveAccount(String issuer, String subject, String token) throws Exception;

    /**
     * Query hợp lệ của endpoint, dạng {@code "?a=b"}. Cần khai khi endpoint có tham số bắt buộc: Spring
     * đọc tham số trước khi kiểm quyền, nên request thiếu tham số nhận 400 thay vì 403.
     */
    protected String query(String endpoint) {
        return "";
    }

    /** Thay path variable không phải UUID bằng giá trị hợp lệ; phần còn lại nhận UUID ngẫu nhiên. */
    protected String path(String path) {
        return path;
    }

    /** JSON hợp lệ của endpoint; cần khai với cùng lý do như {@link #query}. */
    protected String body(String endpoint) {
        return "{}";
    }

    /** Service có API nội bộ thì nhận token service, và trả 403 ở API người dùng thay vì 401. */
    protected boolean acceptsServiceTokens() {
        return false;
    }

    /** Service tạo hồ sơ thì nhận token chưa có hồ sơ, và trả 403 ở API khác thay vì 401. */
    protected boolean acceptsUnprovisionedUsers() {
        return false;
    }

    @Test
    void everyEndpointIsInTheMatrix() {
        assertThat(endpoints().keySet()).containsExactlyInAnyOrderElementsOf(registeredEndpoints());
    }

    @TestFactory
    Stream<DynamicTest> allowsAndDeniesEveryCaller() {
        Key key = Key.generate();
        ISSUER.available(true);
        ISSUER.publish(key);
        List<DynamicTest> tests = new ArrayList<>();
        endpoints().forEach((endpoint, access) -> {
            for (Caller caller : Caller.values()) {
                tests.add(DynamicTest.dynamicTest(
                        "%s: %s %s".formatted(endpoint, caller, access.allows(caller) ? "allowed" : "denied"),
                        () -> check(endpoint, access, caller, key)));
            }
        });
        return tests.stream();
    }

    private void check(String endpoint, EndpointAccess access, Caller caller, Key key) throws Exception {
        String[] parts = endpoint.split(" ", 2);
        String path = path(parts[1]).replaceAll("\\{[^}]+}", UUID.randomUUID().toString()) + query(endpoint);

        HttpResponse<String> response = send(parts[0], path, tokenOf(caller, key), body(endpoint));

        if (access.allows(caller)) {
            // Dữ liệu giả nên có thể nhận 400 hay 404 của nghiệp vụ; điều cần kiểm là đã qua lớp quyền.
            assertThat(response.statusCode()).isNotIn(401, 403).isLessThan(500);
            return;
        }
        int denied = isRejectedBeforeAuthorization(caller) ? 401 : 403;
        assertThat(response.statusCode()).isEqualTo(denied);
        assertThat(response.body()).contains(denied == 401 ? "UNAUTHENTICATED" : "ACCESS_DENIED");
    }

    private boolean isRejectedBeforeAuthorization(Caller caller) {
        return caller == Caller.ANONYMOUS
                || caller == Caller.UNPROVISIONED && !acceptsUnprovisionedUsers()
                || caller.isService() && !acceptsServiceTokens();
    }

    private String tokenOf(Caller caller, Key key) throws Exception {
        if (caller == Caller.ANONYMOUS) {
            return null;
        }
        String subject = UUID.randomUUID().toString();
        Map<String, Object> claims = userClaims(subject);
        if (caller.isService()) {
            claims.put("azp", "delivery-service");
            claims.put("aud", List.of("nitrogen-learner-internal"));
            claims.put("nitrogen_principal_type", "service");
            if (caller == Caller.SERVICE) {
                claims.put("scope", "accounts:read");
            }
        } else if (caller == Caller.STUDENT || caller == Caller.TEACHER || caller == Caller.ADMIN) {
            // Role mặc định của Keycloak đi kèm, như token thật.
            claims.put("realm_access", Map.of("roles", List.of(caller.name(), "offline_access")));
        }
        String token = key.sign(claims);
        if (caller.hasProfile()) {
            givenActiveAccount(TestTokenIssuer.ISSUER, subject, token);
        }
        return token;
    }

    private Set<String> registeredEndpoints() {
        Set<String> endpoints = new TreeSet<>();
        mappings.getHandlerMethods().forEach((info, handler) -> {
            // Bỏ controller của Spring Boot và springdoc.
            if (!handler.getBeanType().getName().startsWith("org.")) {
                endpoints.addAll(describe(info));
            }
        });
        return endpoints;
    }

    private static List<String> describe(RequestMappingInfo info) {
        List<String> methods = info.getMethodsCondition().getMethods().stream().map(Enum::name).toList();
        return info.getPatternValues().stream()
                .flatMap(path -> (methods.isEmpty() ? List.of("ANY") : methods).stream()
                        .map(method -> method + " " + path))
                .toList();
    }
}
