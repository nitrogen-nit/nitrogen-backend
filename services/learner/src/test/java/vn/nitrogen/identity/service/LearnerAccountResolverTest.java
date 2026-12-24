package vn.nitrogen.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.CannotCreateTransactionException;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.domain.User;
import vn.nitrogen.identity.repository.OAuthAccountRepository;
import vn.nitrogen.platform.security.AccountResolver;

@Tag("unit")
class LearnerAccountResolverTest {

    private static final String ISSUER = "http://localhost:8180/realms/nitrogen";

    private static final String SUBJECT = "keycloak-user-123";

    private OAuthAccountRepository repository;

    private LearnerAccountResolver resolver;

    @BeforeEach
    void setUp() {
        repository = mock(OAuthAccountRepository.class);
        resolver = new LearnerAccountResolver(repository);
    }

    @Test
    void shouldResolveActiveUser() {
        UUID userId = UUID.randomUUID();
        User user = User.active("student@example.com", "Student");
        ReflectionTestUtils.setField(user, "id", userId);
        OAuthAccount account = mock(OAuthAccount.class);
        when(account.getUser()).thenReturn(user);
        when(repository.findWithUserByIssuerAndProviderSubject(ISSUER, SUBJECT))
                .thenReturn(Optional.of(account));

        AccountResolver.Resolution result = resolver.resolve(createJwt(ISSUER, SUBJECT));

        assertThat(result).isInstanceOf(AccountResolver.Active.class);
        assertThat(((AccountResolver.Active) result).userId()).isEqualTo(userId);
    }

    @Test
    void shouldReturnUnknownWhenMappingDoesNotExist() {
        when(repository.findWithUserByIssuerAndProviderSubject(ISSUER, SUBJECT))
                .thenReturn(Optional.empty());

        AccountResolver.Resolution result = resolver.resolve(createJwt(ISSUER, SUBJECT));

        assertThat(result).isInstanceOf(AccountResolver.Unknown.class);
    }

    @Test
    void shouldRejectDisabledUser() {
        User user = User.active("disabled@example.com", "Disabled User");
        user.disable();
        OAuthAccount account = mock(OAuthAccount.class);
        when(account.getUser()).thenReturn(user);
        when(repository.findWithUserByIssuerAndProviderSubject(ISSUER, SUBJECT))
                .thenReturn(Optional.of(account));

        AccountResolver.Resolution result = resolver.resolve(createJwt(ISSUER, SUBJECT));

        assertThat(result).isInstanceOf(AccountResolver.Inactive.class);
    }

    @Test
    void shouldReturnUnavailableWhenDatabaseFails() {
        when(repository.findWithUserByIssuerAndProviderSubject(ISSUER, SUBJECT))
                .thenThrow(new DataAccessResourceFailureException("Database unavailable"));

        AccountResolver.Resolution result = resolver.resolve(createJwt(ISSUER, SUBJECT));

        assertThat(result).isInstanceOf(AccountResolver.Unavailable.class);
    }

    @Test
    void connectionFailureIsUnavailable() {
        when(repository.findWithUserByIssuerAndProviderSubject(ISSUER, SUBJECT))
                .thenThrow(new CannotCreateTransactionException("db down"));

        AccountResolver.Resolution result = resolver.resolve(createJwt(ISSUER, SUBJECT));

        assertThat(result).isInstanceOf(AccountResolver.Unavailable.class);
    }

    @Test
    void shouldNotResolveIdentityFromDifferentIssuer() {
        String anotherIssuer = "https://another-idp.example.com/realms/nitrogen";
        when(repository.findWithUserByIssuerAndProviderSubject(anotherIssuer, SUBJECT))
                .thenReturn(Optional.empty());

        AccountResolver.Resolution result = resolver.resolve(createJwt(anotherIssuer, SUBJECT));

        assertThat(result).isInstanceOf(AccountResolver.Unknown.class);
    }

    @Test
    void shouldReturnUnknownWhenIssuerClaimIsMissing() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject(SUBJECT)
                .build();

        AccountResolver.Resolution result = resolver.resolve(jwt);

        assertThat(result).isInstanceOf(AccountResolver.Unknown.class);
        verify(repository, never()).findWithUserByIssuerAndProviderSubject(any(), any());
    }

    @Test
    void shouldReturnUnknownWhenSubjectClaimIsMissing() {
        Jwt jwt = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .claim("iss", ISSUER)
                .build();

        AccountResolver.Resolution result = resolver.resolve(jwt);

        assertThat(result).isInstanceOf(AccountResolver.Unknown.class);
        verify(repository, never()).findWithUserByIssuerAndProviderSubject(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shouldReturnUnknownWhenIssuerIsBlank(String issuer) {
        AccountResolver.Resolution result = resolver.resolve(createJwt(issuer, SUBJECT));

        assertThat(result).isInstanceOf(AccountResolver.Unknown.class);
        verify(repository, never()).findWithUserByIssuerAndProviderSubject(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shouldReturnUnknownWhenSubjectIsBlank(String subject) {
        AccountResolver.Resolution result = resolver.resolve(createJwt(ISSUER, subject));

        assertThat(result).isInstanceOf(AccountResolver.Unknown.class);
        verify(repository, never()).findWithUserByIssuerAndProviderSubject(any(), any());
    }

    private Jwt createJwt(String issuer, String subject) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .claim("iss", issuer)
                .subject(subject)
                .build();
    }
}
