package vn.nitrogen.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;

@Tag("unit")
class AuthenticatedUserTest {

    @Test
    void returnsUserIdFromAuthenticatedSubject() {
        UUID userId = UUID.randomUUID();

        UUID resolved = AuthenticatedUser.id(
                UsernamePasswordAuthenticationToken.authenticated(userId.toString(), null, List.of()));

        assertThat(resolved).isEqualTo(userId);
    }

    @Test
    void rejectsMissingAuthentication() {
        assertThatThrownBy(() -> AuthenticatedUser.id(null))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    @Test
    void rejectsUnauthenticatedToken() {
        UsernamePasswordAuthenticationToken token =
                UsernamePasswordAuthenticationToken.unauthenticated(UUID.randomUUID().toString(), null);

        assertThatThrownBy(() -> AuthenticatedUser.id(token))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    @Test
    void rejectsUnprovisionedUserEvenWhenSubjectIsUuid() {
        var principal = new NitrogenUnprovisionedPrincipal("https://issuer.test", UUID.randomUUID().toString());
        var token = new NitrogenUnprovisionedToken(principal, null, List.of());

        assertThatThrownBy(() -> AuthenticatedUser.id(token))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    @Test
    void rejectsSubjectThatIsNotUserId() {
        UsernamePasswordAuthenticationToken token =
                UsernamePasswordAuthenticationToken.authenticated("not-a-uuid", null, List.of());

        assertThatThrownBy(() -> AuthenticatedUser.id(token))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED);
                    assertThat(ex).hasMessage("Token subject is not a user id.");
                });
    }
}
