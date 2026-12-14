package vn.nitrogen.platform.security;

import java.util.Objects;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Cổng ánh xạ access token của người dùng sang tài khoản Nitrogen.
 *
 * <p>{@link NitrogenJwtAuthenticationConverter} gọi cổng này cho mọi token user principal,
 * sau khi chữ ký và claim đã được kiểm, với cặp {@code (iss, sub)} trong {@link Jwt}.
 * Token của service ({@link NitrogenServicePrincipal}) không đi qua đây.
 *
 * <p>Kết quả có kiểu thay vì {@code Optional}, để tách lỗi của người gọi khỏi lỗi hạ tầng:
 * <ul>
 *   <li>{@link Active}: tài khoản đang hoạt động, request đi tiếp với {@code userId};</li>
 *   <li>{@link Inactive}: tài khoản bị khoá hoặc vô hiệu ⇒ 401 {@code invalid_token};</li>
 *   <li>{@link Unknown}: không có tài khoản khớp ⇒ 401 {@code invalid_token}, cùng thông
 *       điệp với {@link Inactive} để không lộ tài khoản nào tồn tại;</li>
 *   <li>{@link Unavailable}: không tra được trạng thái có thẩm quyền (database, learner
 *       lỗi) ⇒ 503. Không cho truy cập và không giả làm token sai.</li>
 * </ul>
 *
 * <p>Mỗi service khai báo bean riêng: learner tra database, các service khác tra projection
 * tài khoản. Không có bean thì {@link JwtDecoderConfig} chọn
 * {@link ClaimAccountResolver} (chỉ local/dev/test, khi được bật) hoặc một resolver luôn
 * trả {@link Unavailable}.
 */
@FunctionalInterface
public interface AccountResolver {

    /**
     * Tra tài khoản ứng với token.
     *
     * @param jwt access token người dùng đã được {@link NitrogenJwtValidators} chấp nhận
     * @return trạng thái tài khoản; không bao giờ {@code null}
     */
    Resolution resolve(Jwt jwt);

    /** Kết quả tra tài khoản; {@code switch} trên sealed interface buộc xử lý đủ bốn trường hợp. */
    sealed interface Resolution permits Active, Inactive, Unknown, Unavailable {}

    /**
     * Tài khoản đang hoạt động.
     *
     * @param userId UUID người dùng Nitrogen ({@code users.id}), không phải {@code sub}
     */
    record Active(UUID userId) implements Resolution {
        public Active {
            Objects.requireNonNull(userId, "userId");
        }
    }

    /** Tài khoản tồn tại nhưng bị khoá hoặc vô hiệu ở learner. */
    record Inactive() implements Resolution {}

    /** Không có tài khoản Nitrogen nào liên kết với {@code (iss, sub)} của token. */
    record Unknown() implements Resolution {}

    /** Không xác định được trạng thái vì phụ thuộc lỗi; request bị từ chối với 503. */
    record Unavailable() implements Resolution {}
}
