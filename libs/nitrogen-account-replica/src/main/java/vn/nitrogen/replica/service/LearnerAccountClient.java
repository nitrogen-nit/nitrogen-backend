package vn.nitrogen.replica.service;

import java.net.http.HttpClient;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vn.nitrogen.common.error.ErrorCode;
import vn.nitrogen.platform.observability.CorrelationId;
import vn.nitrogen.platform.security.ServiceTokenInterceptor;
import vn.nitrogen.replica.domain.KnownUser;

/**
 * Gọi API nội bộ của learner ({@code contracts/openapi/learner-internal-api.yaml}) bằng token
 * client credentials; token được giữ lại tới khi gần hết hạn.
 *
 * <p>{@code verifiedAt} của kết quả là lúc <b>trước</b> khi gửi request: learner có thể đổi trạng
 * thái ngay sau khi đọc, nên lấy lúc nhận response sẽ khai mới hơn thực tế.
 */
@Component
@ConditionalOnProperty("nitrogen.learner.base-url")
public class LearnerAccountClient {

    private final RestClient learner;

    public LearnerAccountClient(LearnerProperties properties) {
        var requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build());
        requestFactory.setReadTimeout(properties.readTimeout());
        this.learner = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory)
                .requestInterceptor(ServiceTokenInterceptor.create(
                        "learner", properties.tokenUri(), properties.clientId(), properties.clientSecret(),
                        Set.of("accounts:read"), requestFactory))
                .build();
    }

    /** @return rỗng khi learner khẳng định không có tài khoản */
    public Optional<KnownUser> lookup(String issuer, String subject) {
        Instant observedAt = Instant.now();
        try {
            AccountState state = call(() -> learner.get()
                    .uri("/internal/v1/accounts/lookup?issuer={issuer}&subject={subject}", issuer, subject)
                    .header(CorrelationId.HEADER_NAME, CorrelationId.currentUuidOrNew().toString())
                    .retrieve()
                    .body(AccountState.class));
            return Optional.of(state.toKnownUser(observedAt));
        } catch (AccountNotFoundException notFound) {
            return Optional.empty();
        }
    }

    public Page page(UUID after, int limit) {
        Instant observedAt = Instant.now();
        AccountStatePage page = call(() -> learner.get()
                .uri(uri -> {
                    uri.path("/internal/v1/accounts").queryParam("limit", limit);
                    if (after != null) {
                        uri.queryParam("after", after);
                    }
                    return uri.build();
                })
                .retrieve()
                .body(AccountStatePage.class));
        return new Page(page.items().stream().map(state -> state.toKnownUser(observedAt)).toList(),
                page.nextCursor());
    }

    private static <T> T call(Supplier<T> request) {
        try {
            T body = request.get();
            if (body == null) {
                throw new LearnerUnavailableException("Learner returned an empty body");
            }
            return body;
        } catch (HttpClientErrorException.NotFound ex) {
            // 404 khác (sai URL, learner bản cũ) không phải câu trả lời về tài khoản.
            if (ex.getResponseBodyAsString().contains('"' + ErrorCode.ACCOUNT_NOT_FOUND.name() + '"')) {
                throw new AccountNotFoundException();
            }
            throw new LearnerUnavailableException("Learner internal API not found", ex);
        } catch (RestClientException | OAuth2AuthorizationException ex) {
            throw new LearnerUnavailableException("Learner account lookup failed", ex);
        }
    }

    /** @param nextCursor {@code null} ở trang cuối */
    public record Page(List<KnownUser> users, UUID nextCursor) {
    }

    record AccountState(UUID userId, String issuer, String subject, String status, Long version) {

        KnownUser toKnownUser(Instant observedAt) {
            if (userId == null || issuer == null || subject == null || status == null || version == null) {
                throw new LearnerUnavailableException("Learner returned an incomplete account state");
            }
            return new KnownUser(issuer, subject, userId, status, version, observedAt);
        }
    }

    record AccountStatePage(List<AccountState> items, UUID nextCursor) {

        AccountStatePage {
            items = Objects.requireNonNullElse(items, List.of());
        }
    }

    private static final class AccountNotFoundException extends RuntimeException {

        private static final long serialVersionUID = 1L;
    }
}
