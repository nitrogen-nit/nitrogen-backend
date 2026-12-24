package vn.nitrogen.identity.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vn.nitrogen.platform.security.ServiceTokenInterceptor;

/**
 * Keycloak Admin API, chỉ những thao tác learner cần. Mọi lệnh ghi đều idempotent.
 *
 * <p>{@code subject} là id của user ở Keycloak, tức claim {@code sub}.
 */
@Component
class KeycloakAdminClient {

    private static final Logger log = LoggerFactory.getLogger(KeycloakAdminClient.class);
    private static final String REALM_ROLES = "/users/{subject}/role-mappings/realm";
    private static final ParameterizedTypeReference<List<RealmRole>> ROLE_LIST = new ParameterizedTypeReference<>() {
    };

    /** {@code null} khi chưa cấu hình: mọi thao tác báo không khả dụng thay vì chặn service khởi động. */
    private final RestClient keycloak;

    KeycloakAdminClient(KeycloakAdminProperties properties) {
        this.keycloak = properties.realmUrl() == null || properties.realmUrl().isBlank() ? null : client(properties);
    }

    private static RestClient client(KeycloakAdminProperties properties) {
        var requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build());
        requestFactory.setReadTimeout(properties.readTimeout());
        return RestClient.builder()
                .baseUrl(properties.realmUrl())
                .requestFactory(requestFactory)
                .requestInterceptor(ServiceTokenInterceptor.create("keycloak-admin", properties.tokenUri(),
                        properties.clientId(), properties.clientSecret(), Set.of(), requestFactory))
                .build();
    }

    /** Role hiệu lực, kể cả role nhận qua composite hay group. */
    Set<String> roles(String subject) {
        return roleList(subject, "/composite").stream()
                .map(role -> role.name().toUpperCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    void setEnabled(String subject, boolean enabled) {
        call(() -> keycloak.put().uri("/users/{subject}", subject)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("enabled", enabled))
                .retrieve().toBodilessEntity());
    }

    /** Kết thúc mọi phiên và refresh token. Access token đã phát vẫn còn tới khi hết hạn. */
    void logout(String subject) {
        call(() -> keycloak.post().uri("/users/{subject}/logout", subject).retrieve().toBodilessEntity());
    }

    void grantRole(String subject, String role) {
        find(roleList(subject, "/available"), role)
                .ifPresent(found -> changeRole(HttpMethod.POST, subject, found));
    }

    void revokeRole(String subject, String role) {
        find(roleList(subject, ""), role)
                .ifPresent(found -> changeRole(HttpMethod.DELETE, subject, found));
    }

    private void changeRole(HttpMethod method, String subject, RealmRole role) {
        call(() -> keycloak.method(method).uri(REALM_ROLES, subject)
                .contentType(MediaType.APPLICATION_JSON)
                .body(List.of(role))
                .retrieve().toBodilessEntity());
    }

    private static Optional<RealmRole> find(List<RealmRole> roles, String name) {
        return roles.stream().filter(role -> role.name().equals(name)).findFirst();
    }

    private List<RealmRole> roleList(String subject, String kind) {
        List<RealmRole> roles = call(() -> keycloak.get().uri(REALM_ROLES + kind, subject)
                .retrieve().body(ROLE_LIST));
        return roles == null ? List.of() : roles;
    }

    private <T> T call(Supplier<T> request) {
        if (keycloak == null) {
            throw new KeycloakUnavailableException(new IllegalStateException("nitrogen.keycloak-admin is not configured"));
        }
        long startedAt = System.nanoTime();
        try {
            return request.get();
        } catch (HttpClientErrorException.NotFound ex) {
            // Chỉ câu trả lời của Admin API về user mới nói lên user không còn; 404 khác là sai cấu hình.
            if (ex.getResponseBodyAsString().contains("User not found")) {
                throw new KeycloakUserNotFoundException();
            }
            throw unavailable(ex, startedAt);
        } catch (RestClientException | OAuth2AuthorizationException ex) {
            throw unavailable(ex, startedAt);
        }
    }

    /** Người gọi chỉ thấy 503, nên lý do phải có trong log. Chỉ ghi loại lỗi: message có thể chứa body. */
    private static KeycloakUnavailableException unavailable(Exception ex, long startedAt) {
        Throwable root = NestedExceptionUtils.getMostSpecificCause(ex);
        log.warn("Keycloak Admin API call failed after {} ms: {} caused by {}",
                Duration.ofNanos(System.nanoTime() - startedAt).toMillis(),
                ex.getClass().getSimpleName(), root.getClass().getSimpleName());
        return new KeycloakUnavailableException(ex);
    }

    record RealmRole(String id, String name) {
    }
}
