package vn.nitrogen.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Locale;
import vn.nitrogen.common.domain.AbstractIdentifiableEntity;

@Entity
@Table(schema = "identity", name = "users")
public class User extends AbstractIdentifiableEntity {

    @Column(name = "email", nullable = false, length = 255)
    private String email;

    @Column(name = "display_name", nullable = false, length = 255)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone = "Asia/Ho_Chi_Minh";

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    protected User() {
    }

    private User(String email, String displayName, UserStatus status) {
        this.email = normalizeEmail(email);
        this.displayName = displayName;
        this.status = status;
    }

    public static User active(String email, String displayName) {
        return new User(email, displayName, UserStatus.ACTIVE);
    }

    /** User tạo từ Keycloak qua /me: email đã được Keycloak xác minh, không có mật khẩu ở Nitrogen. */
    public static User provisioned(String email, String displayName, Instant emailVerifiedAt) {
        User user = new User(email, displayName, UserStatus.ACTIVE);
        user.emailVerified = true;
        user.emailVerifiedAt = emailVerifiedAt;
        return user;
    }

    /**
     * Tài khoản vừa tự đăng ký bằng email/password: {@code PENDING} cho tới khi
     * email được xác minh.
     */
    public static User registerPending(String email, String displayName, String passwordHash) {
        User user = new User(email, displayName, UserStatus.PENDING);
        user.passwordHash = passwordHash;
        return user;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public UserStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public void disable() {
        status = UserStatus.DISABLED;
    }

    public void lock() {
        status = UserStatus.LOCKED;
    }

    /** Mở khoá không thay cho xác minh email: tài khoản chưa xác minh trở về {@code PENDING}. */
    public void unlock() {
        status = emailVerified ? UserStatus.ACTIVE : UserStatus.PENDING;
    }

    /** Bị quản trị viên chặn; khác với {@code PENDING} là chưa xác minh email. */
    public boolean isBlocked() {
        return status == UserStatus.LOCKED || status == UserStatus.DISABLED;
    }

    /** Đặt lại mật khẩu đã băm. Băm là việc của tầng service, không phải domain. */
    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /**
     * Đánh dấu email đã xác thực; cờ và mốc thời gian luôn đi cùng nhau.
     *
     * <p>Tài khoản {@code PENDING} chỉ chờ bước này nên được kích hoạt luôn.
     * Tài khoản đang {@code LOCKED}/{@code DISABLED} giữ nguyên trạng thái —
     * xác minh email không phải đường mở khoá.
     */
    public void verifyEmail(Instant verifiedAt) {
        this.emailVerified = true;
        this.emailVerifiedAt = verifiedAt;
        if (status == UserStatus.PENDING) {
            status = UserStatus.ACTIVE;
        }
    }

    public void recordLogin(Instant loginAt) {
        this.lastLoginAt = loginAt;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    private static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
