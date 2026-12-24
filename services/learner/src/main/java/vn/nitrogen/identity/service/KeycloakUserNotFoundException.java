package vn.nitrogen.identity.service;

import java.io.Serial;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;

/** User đã bị xoá ở Keycloak nhưng còn hồ sơ ở learner. */
class KeycloakUserNotFoundException extends BusinessException {

    @Serial
    private static final long serialVersionUID = 1L;

    KeycloakUserNotFoundException() {
        super(ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.ACCOUNT_NOT_FOUND.status(),
                "The account does not exist in the identity provider.");
    }
}
