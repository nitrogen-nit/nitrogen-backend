package vn.nitrogen.common.error;

import org.springframework.http.HttpStatus;

/**
 * Mã lỗi ổn định trả ra client.
 *
 * <p>Đây là <b>contract</b>: web bắt theo mã, không bắt theo message. Đổi hoặc bỏ
 * một mã là breaking change — thêm mã mới thì không.
 */
public enum ErrorCode {

    // ── attempt runtime (§5) ──
    ATTEMPT_NOT_FOUND(HttpStatus.NOT_FOUND),
    ATTEMPT_NOT_EDITABLE(HttpStatus.CONFLICT),
    ATTEMPT_ALREADY_SUBMITTED(HttpStatus.CONFLICT),
    ATTEMPT_DEADLINE_PASSED(HttpStatus.CONFLICT),
    ATTEMPT_ACTIVE_EXISTS(HttpStatus.CONFLICT),
    STALE_VERSION(HttpStatus.CONFLICT),

    // ── content/version (§13) ──
    VERSION_NOT_PUBLISHED(HttpStatus.CONFLICT),
    VERSION_IMMUTABLE(HttpStatus.CONFLICT),

    // ── payload (§13.3) ──
    RESPONSE_SCHEMA_INVALID(HttpStatus.BAD_REQUEST),
    UNSUPPORTED_SCHEMA_VERSION(HttpStatus.BAD_REQUEST),

    // ── identity ──
    PASSWORD_POLICY_VIOLATION(HttpStatus.BAD_REQUEST),
    EMAIL_VERIFICATION_TOKEN_INVALID(HttpStatus.BAD_REQUEST),
    EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN),
    ACCOUNT_LINK_REQUIRED(HttpStatus.CONFLICT),
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND),
    ADMIN_SELF_CHANGE(HttpStatus.CONFLICT),
    ROLE_INHERITED(HttpStatus.CONFLICT),

    // ── chung ──
    NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    ACCESS_DENIED(HttpStatus.FORBIDDEN),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
