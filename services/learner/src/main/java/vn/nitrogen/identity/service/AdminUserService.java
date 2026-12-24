package vn.nitrogen.identity.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.function.Function;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.nitrogen.administration.api.AuditApi;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;
import vn.nitrogen.identity.domain.KeycloakSyncStatus;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.domain.User;
import vn.nitrogen.identity.domain.UserStatus;
import vn.nitrogen.identity.dto.AccountStatusFilter;
import vn.nitrogen.identity.dto.AdminUserDetail;
import vn.nitrogen.identity.dto.AdminUserPage;
import vn.nitrogen.identity.dto.AdminUserSummary;
import vn.nitrogen.identity.dto.AssignableRole;
import vn.nitrogen.identity.repository.AdminLeaseRepository;
import vn.nitrogen.identity.repository.KeycloakSyncRepository;
import vn.nitrogen.identity.repository.OAuthAccountRepository;
import vn.nitrogen.identity.repository.UserRepository;
import vn.nitrogen.platform.security.NitrogenPrincipal;

/**
 * Tìm, khoá, mở khoá tài khoản và gán role.
 *
 * <p><b>Luôn còn ít nhất một ADMIN.</b> Mọi thay đổi chạy tuần tự nhờ {@link AdminLeaseRepository};
 * trong lúc giữ lease, người gọi phải đang {@code ACTIVE} ở đây và đang có role ADMIN ở Keycloak (không tin role trong
 * token vì nó có thể cũ), và không được tự khoá hay tự gỡ ADMIN. Vì vậy sau mỗi thay đổi, chính
 * người gọi vẫn là ADMIN, kể cả khi hai ADMIN thao tác lên nhau cùng lúc.
 *
 * <p>Trạng thái khoá thuộc learner: ghi cùng transaction với audit, event và việc đồng bộ, rồi
 * {@link KeycloakSyncJob} đưa sang Keycloak. Role thuộc Keycloak: gọi thẳng, không lưu ở đây; audit ghi
 * yêu cầu trước khi gọi và kết quả sau khi gọi, nên dừng giữa chừng vẫn còn dấu vết.
 *
 * <p>Không gọi Keycloak khi đang mở transaction (ADR 0003).
 */
@Service
@Profile("core")
public class AdminUserService {

    static final String TARGET = "USER";
    private static final String ADMIN = "ADMIN";
    /** Dài hơn tổng timeout của mọi lần gọi Keycloak trong một thao tác. */
    private static final Duration LEASE = Duration.ofMinutes(1);
    private static final Duration MAX_WAIT = Duration.ofSeconds(5);

    private final UserRepository users;
    private final OAuthAccountRepository oauthAccounts;
    private final KeycloakSyncRepository syncs;
    private final AdminLeaseRepository lease;
    private final KeycloakAdminClient keycloak;
    private final IdentityEventPublisher events;
    private final AuditApi audit;
    private final TransactionTemplate transactions;

    AdminUserService(
            UserRepository users,
            OAuthAccountRepository oauthAccounts,
            KeycloakSyncRepository syncs,
            AdminLeaseRepository lease,
            KeycloakAdminClient keycloak,
            IdentityEventPublisher events,
            AuditApi audit,
            TransactionTemplate transactions) {
        this.users = users;
        this.oauthAccounts = oauthAccounts;
        this.syncs = syncs;
        this.lease = lease;
        this.keycloak = keycloak;
        this.events = events;
        this.audit = audit;
        this.transactions = transactions;
    }

    @Transactional(readOnly = true)
    public AdminUserPage search(String query, AccountStatusFilter status, int page, int size) {
        String escaped = query.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        List<UserStatus> statuses = status == null
                ? List.of(UserStatus.values()) : List.of(UserStatus.valueOf(status.name()));
        // Thêm id để thứ tự không đổi giữa các trang khi trùng thời điểm tạo.
        Page<User> found = users.search("%" + escaped + "%", statuses,
                PageRequest.of(page, size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"))));

        Map<UUID, KeycloakSyncStatus> synced = syncs.statuses(found.map(User::getId).getContent());
        return new AdminUserPage(
                found.map(user -> summary(user, synced.get(user.getId()))).getContent(),
                page, size, found.getTotalElements());
    }

    public AdminUserDetail get(UUID userId) {
        User user = users.findById(userId).orElseThrow(AdminUserService::notFound);
        Set<String> roles = subjectOf(userId) instanceof String subject
                ? knownRoles(keycloak.roles(subject)) : Set.of();
        return new AdminUserDetail(summary(user), roles);
    }

    public AdminUserSummary lock(NitrogenPrincipal actor, UUID userId, String reason) {
        requireOtherUser(actor, userId);
        return changeStatus(actor, userId, true, "USER_LOCKED", reason, User::lock);
    }

    public AdminUserSummary unlock(NitrogenPrincipal actor, UUID userId, String reason) {
        return changeStatus(actor, userId, false, "USER_UNLOCKED", reason, User::unlock);
    }

    public void grantRole(NitrogenPrincipal actor, UUID userId, AssignableRole role) {
        changeRole(actor, userId, role.name(), true);
    }

    public void revokeRole(NitrogenPrincipal actor, UUID userId, AssignableRole role) {
        if (role == AssignableRole.ADMIN) {
            requireOtherUser(actor, userId);
        }
        changeRole(actor, userId, role.name(), false);
    }

    private AdminUserSummary changeStatus(NitrogenPrincipal actor, UUID userId, boolean block, String action,
                                          String reason, Consumer<User> change) {
        return exclusively(holder -> {
            requireAccount(userId);
            requireCurrentAdmin(actor);
            return transactions.execute(status -> {
                requireLease(holder);
                User user = users.findById(userId).orElseThrow(AdminUserService::notFound);
                Instant now = Instant.now();
                if (user.isBlocked() == block) {
                    // Đã đúng trạng thái: chỉ cho đồng bộ chạy lại nếu lần trước hỏng hẳn.
                    if (syncStatus(userId) == KeycloakSyncStatus.FAILED) {
                        syncs.request(userId, now);
                    }
                    return summary(user);
                }

                UserStatus previous = user.getStatus();
                change.accept(user);
                users.saveAndFlush(user);
                audit.record(actor.userId(), action, TARGET, userId, reason);
                List<OAuthAccount> accounts =
                        oauthAccounts.findByUserIdAndProvider(userId, ProfileBootstrapService.PROVIDER);
                accounts.forEach(account -> events.userStatusChanged(
                        user, account.getIssuer(), account.getProviderSubject(), previous, now));
                if (!accounts.isEmpty()) {
                    syncs.request(userId, now);
                }
                return summary(user);
            });
        });
    }

    private void changeRole(NitrogenPrincipal actor, UUID userId, String role, boolean grant) {
        exclusively(holder -> {
            requireAccount(userId);
            requireCurrentAdmin(actor);
            String subject = subjectOf(userId);
            if (subject == null) {
                throw new BusinessException(ErrorCode.ACCOUNT_LINK_REQUIRED, ErrorCode.ACCOUNT_LINK_REQUIRED.status(),
                        "The account is not linked to the identity provider.");
            }
            if (keycloak.roles(subject).contains(role) == grant) {
                return null;
            }

            String action = grant ? "USER_ROLE_GRANT" : "USER_ROLE_REVOKE";
            transactions.executeWithoutResult(status -> {
                requireLease(holder);
                audit.record(actor.userId(), action + "_REQUESTED", TARGET, userId, role);
            });
            RoleChange result = applyRole(subject, role, grant);
            transactions.executeWithoutResult(status ->
                    audit.record(actor.userId(), action + "_" + result.outcome(), TARGET, userId, role));
            if (result.failure() != null) {
                throw result.failure();
            }
            return null;
        });
    }

    private enum Outcome {
        SUCCEEDED,
        FAILED,
        /** Mất liên lạc sau khi gửi lệnh: có thể đã áp dụng. Gọi lại là an toàn. */
        UNCONFIRMED
    }

    private record RoleChange(Outcome outcome, BusinessException failure) {
    }

    private RoleChange applyRole(String subject, String role, boolean grant) {
        try {
            if (grant) {
                // Trước khi gán: role mới bắt buộc OTP, phiên cũ không được mang role đó mà chưa qua OTP.
                keycloak.logout(subject);
                keycloak.grantRole(subject, role);
            } else {
                keycloak.revokeRole(subject, role);
                // Chỉ gỡ được role gán trực tiếp; role đến từ group hay role khác vẫn còn hiệu lực.
                if (keycloak.roles(subject).contains(role)) {
                    return new RoleChange(Outcome.FAILED, new BusinessException(ErrorCode.ROLE_INHERITED,
                            ErrorCode.ROLE_INHERITED.status(),
                            "The role comes from a group or another role in the identity provider."));
                }
            }
            return new RoleChange(Outcome.SUCCEEDED, null);
        } catch (KeycloakUserNotFoundException ex) {
            return new RoleChange(Outcome.FAILED, ex);
        } catch (KeycloakUnavailableException ex) {
            return reconcile(subject, role, grant, ex);
        }
    }

    private RoleChange reconcile(String subject, String role, boolean grant, KeycloakUnavailableException failure) {
        try {
            return keycloak.roles(subject).contains(role) == grant
                    ? new RoleChange(Outcome.SUCCEEDED, null)
                    : new RoleChange(Outcome.FAILED, failure);
        } catch (KeycloakUnavailableException stillDown) {
            return new RoleChange(Outcome.UNCONFIRMED, failure);
        }
    }

    private <T> T exclusively(Function<UUID, T> change) {
        UUID holder = UUID.randomUUID();
        long deadline = System.nanoTime() + MAX_WAIT.toNanos();
        while (!lease.tryAcquire(holder, LEASE)) {
            if (System.nanoTime() > deadline) {
                throw busy();
            }
            LockSupport.parkNanos(Duration.ofMillis(100).toNanos());
        }
        try {
            return change.apply(holder);
        } finally {
            lease.release(holder);
        }
    }

    private void requireLease(UUID holder) {
        if (!lease.confirm(holder)) {
            throw busy();
        }
    }

    private void requireAccount(UUID userId) {
        if (!users.existsById(userId)) {
            throw notFound();
        }
    }

    /** Quyền hiện tại, không phải quyền lúc phát token. Xem Javadoc của class. */
    private void requireCurrentAdmin(NitrogenPrincipal actor) {
        boolean active = users.findById(actor.userId()).filter(User::isActive).isPresent();
        if (!active || !keycloak.roles(actor.subject()).contains(ADMIN)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED, ErrorCode.ACCESS_DENIED.status(),
                    "Administrator role is required.");
        }
    }

    private static void requireOtherUser(NitrogenPrincipal actor, UUID userId) {
        if (actor.userId().equals(userId)) {
            throw new BusinessException(ErrorCode.ADMIN_SELF_CHANGE, ErrorCode.ADMIN_SELF_CHANGE.status(),
                    "Administrators cannot lock themselves or remove their own ADMIN role.");
        }
    }

    private String subjectOf(UUID userId) {
        return oauthAccounts.findByUserIdAndProvider(userId, ProfileBootstrapService.PROVIDER).stream()
                .findFirst().map(OAuthAccount::getProviderSubject).orElse(null);
    }

    private static Set<String> knownRoles(Set<String> roles) {
        Set<String> known = new TreeSet<>(roles);
        known.retainAll(Set.of("STUDENT", "TEACHER", ADMIN));
        return known;
    }

    private KeycloakSyncStatus syncStatus(UUID userId) {
        return syncs.statuses(List.of(userId)).get(userId);
    }

    private AdminUserSummary summary(User user) {
        return summary(user, syncStatus(user.getId()));
    }

    private static AdminUserSummary summary(User user, KeycloakSyncStatus sync) {
        return new AdminUserSummary(user.getId(), user.getEmail(), user.getDisplayName(), user.getStatus().name(),
                sync == null ? null : sync.name(), user.getCreatedAt());
    }

    private static BusinessException busy() {
        return new BusinessException(ErrorCode.SERVICE_UNAVAILABLE, ErrorCode.SERVICE_UNAVAILABLE.status(),
                "Another account change is in progress. Retry the request.");
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND, ErrorCode.ACCOUNT_NOT_FOUND.status(),
                "Account not found.");
    }
}
