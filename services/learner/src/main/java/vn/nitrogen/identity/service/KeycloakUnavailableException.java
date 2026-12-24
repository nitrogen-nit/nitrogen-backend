package vn.nitrogen.identity.service;

import java.io.Serial;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;

/** Keycloak lỗi, timeout hoặc từ chối credential của learner. Với lệnh ghi, không biết đã áp dụng hay chưa. */
class KeycloakUnavailableException extends BusinessException {

    @Serial
    private static final long serialVersionUID = 1L;

    KeycloakUnavailableException(Throwable cause) {
        super(ErrorCode.SERVICE_UNAVAILABLE, ErrorCode.SERVICE_UNAVAILABLE.status(),
                "The identity provider is temporarily unavailable. Retry the request.");
        initCause(cause);
    }
}
