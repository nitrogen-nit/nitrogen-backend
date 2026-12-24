package vn.nitrogen.identity.service;

import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.nitrogen.administration.api.AuditApi;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.domain.User;
import vn.nitrogen.identity.dto.MeResponse;
import vn.nitrogen.identity.repository.OAuthAccountRepository;
import vn.nitrogen.identity.repository.UserRepository;
import vn.nitrogen.platform.security.NitrogenJwtAuthenticationConverter;

/**
 * Bootstrap hồ sơ từ access token Keycloak. Khoá định danh là (iss, sub), không bao giờ là email.
 *
 * <p>Method ngoài không có transaction: khi PostgreSQL báo vi phạm unique, transaction đó đã hỏng,
 * nên phải rollback xong mới đọc lại được hồ sơ do request song song tạo.
 */
@Profile("core")
@Service
public class ProfileBootstrapService {

    static final String PROVIDER = "keycloak";
    static final String AUDIT_ACTION = "USER_PROVISIONED";
    /** Độ dài cột users.display_name; họ + tên ghép từ Keycloak có thể dài hơn. */
    private static final int DISPLAY_NAME_MAX_LENGTH = 255;

    private final UserRepository users;
    private final OAuthAccountRepository oauthAccounts;
    private final AuditApi audit;
    private final IdentityEventPublisher events;
    private final TransactionTemplate transactions;

    public ProfileBootstrapService(UserRepository users, OAuthAccountRepository oauthAccounts, AuditApi audit,
                                   IdentityEventPublisher events, TransactionTemplate transactions) {
        this.users = users;
        this.oauthAccounts = oauthAccounts;
        this.audit = audit;
        this.events = events;
        this.transactions = transactions;
    }

    @Transactional(propagation = Propagation.NEVER)
    public MeResponse bootstrap(Jwt jwt) {
        try {
            return findOrProvision(jwt);
        } catch (DataAccessResourceFailureException | CannotCreateTransactionException databaseDown) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, ErrorCode.SERVICE_UNAVAILABLE.status(),
                    "The service is temporarily unavailable.");
        }
    }

    private MeResponse findOrProvision(Jwt jwt) {
        String issuer = jwt.getClaimAsString(JwtClaimNames.ISS);
        String subject = jwt.getSubject();
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.status(),
                    "Token does not identify a user.");
        }

        Optional<MeResponse> existing = find(jwt);
        if (existing.isPresent()) {
            return existing.get();
        }
        String email = jwt.getClaimAsString("email");
        if (email == null || email.isBlank() || !Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"))) {
            throw new BusinessException(ErrorCode.EMAIL_NOT_VERIFIED, HttpStatus.FORBIDDEN,
                    "Email must be verified before the profile is created.");
        }
        try {
            return transactions.execute(status -> provision(jwt, issuer, subject, email));
        } catch (DataIntegrityViolationException raceLost) {
            return find(jwt).orElseThrow(ProfileBootstrapService::linkRequired);
        }
    }

    private MeResponse provision(Jwt jwt, String issuer, String subject, String email) {
        if (users.existsByEmailIgnoreCase(email)) {
            // Request song song của cùng (iss, sub) có thể vừa commit sau lần find đầu: đọc lại trước.
            // Vẫn không thấy thì email thuộc tài khoản khác: không tự ghép.
            return find(jwt).orElseThrow(ProfileBootstrapService::linkRequired);
        }
        Instant now = Instant.now();
        User user = users.saveAndFlush(User.provisioned(email, displayName(jwt, email), now));
        oauthAccounts.saveAndFlush(OAuthAccount.link(user, issuer, PROVIDER, subject, email));
        audit.record(user.getId(), AUDIT_ACTION, "USER", user.getId(), null);
        events.userProvisioned(user, issuer, subject, now);
        return toResponse(user, jwt);
    }

    private Optional<MeResponse> find(Jwt jwt) {
        return oauthAccounts.findWithUserByIssuerAndProviderSubject(
                        jwt.getClaimAsString(JwtClaimNames.ISS), jwt.getSubject())
                .map(account -> toResponse(account.getUser(), jwt));
    }

    /** Role lấy từ token như lúc phân quyền, nên giao diện và API luôn thấy cùng một role. */
    private static MeResponse toResponse(User user, Jwt jwt) {
        return new MeResponse(user.getId(), user.getEmail(), user.getDisplayName(),
                user.getStatus().name(), NitrogenJwtAuthenticationConverter.roles(jwt), user.getCreatedAt());
    }

    private static String displayName(Jwt jwt, String email) {
        String name = Stream.of(jwt.getClaimAsString("name"), jwt.getClaimAsString("preferred_username"))
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElseGet(() -> email.split("@", 2)[0]);
        return name.length() <= DISPLAY_NAME_MAX_LENGTH ? name : name.substring(0, DISPLAY_NAME_MAX_LENGTH);
    }

    private static BusinessException linkRequired() {
        return new BusinessException(ErrorCode.ACCOUNT_LINK_REQUIRED, HttpStatus.CONFLICT,
                "This email belongs to an existing account that must be linked first.");
    }
}
