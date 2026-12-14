package vn.nitrogen.platform.security.access;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.platform.security.NitrogenPrincipal;

class AccessPolicyTest {

    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final UUID OTHER_ID = UUID.randomUUID();

    // Trong fixture này, tài nguyên được biểu diễn bằng UUID của chủ sở hữu.
    private final AccessPolicy<UUID> policy = new AccessPolicy<>() {
        @Override
        protected UUID ownerOf(UUID resource) {
            return resource;
        }
    };

    @Test
    void ownerCanReadAndModify() {
        var owner = principal(OWNER_ID, "STUDENT");

        assertThatCode(() -> policy.requireRead(owner, OWNER_ID))
                .doesNotThrowAnyException();
        assertThatCode(() -> policy.requireModify(owner, OWNER_ID))
                .doesNotThrowAnyException();
    }

    @Test
    void adminCanReadButCannotModifyAnotherUsersResource() {
        var admin = principal(OTHER_ID, "ADMIN");

        assertThatCode(() -> policy.requireRead(admin, OWNER_ID))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.requireModify(admin, OWNER_ID))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void nonOwnerWithoutAdminRoleCannotReadOrModify() {
        var student = principal(OTHER_ID, "STUDENT");

        assertThatThrownBy(() -> policy.requireRead(student, OWNER_ID))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> policy.requireModify(student, OWNER_ID))
                .isInstanceOf(BusinessException.class);
    }

    private static NitrogenPrincipal principal(UUID userId, String role) {
        return new NitrogenPrincipal(
                userId, "https://auth.example.test", userId.toString(), Set.of(role));
    }
}
