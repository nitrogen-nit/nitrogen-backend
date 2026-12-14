package vn.nitrogen.platform.security;

import org.springframework.security.core.AuthenticationException;

/**
 * {@link AccountResolver} trả {@link AccountResolver.Unavailable}: không xác định được trạng
 * thái tài khoản vì phụ thuộc lỗi.
 *
 * <p>Là {@link AuthenticationException} để đi theo đường lỗi của resource server, nhưng
 * entry point trong {@link SecurityConfig} trả 503 thay vì 401: client không nên coi đây là
 * token sai rồi bắt người dùng đăng nhập lại.
 */
final class AccountResolutionUnavailableException extends AuthenticationException {

    AccountResolutionUnavailableException() {
        super("Account lookup is temporarily unavailable");
    }
}
