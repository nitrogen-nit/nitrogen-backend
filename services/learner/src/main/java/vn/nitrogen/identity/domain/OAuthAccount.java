package vn.nitrogen.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;
import vn.nitrogen.common.domain.AbstractIdentifiableEntity;

/**
 * Liên kết giữa một {@link User} và một danh tính ở nhà cung cấp OAuth.
 *
 * <p>Tạo qua {@link #link} — không có setter: thông tin do provider cấp,
 * đổi tay ở tầng domain không có nghĩa nghiệp vụ nào. {@code linkedAt} và
 * {@code updatedAt} do lifecycle callback quản lý.
 */
@Entity
@Table(schema = "identity", name = "oauth_accounts")
public class OAuthAccount extends AbstractIdentifiableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "issuer", nullable = false, length = 512)
    private String issuer;

    @Column(name = "provider", nullable = false, length = 64)
    private String provider;

    @Column(name = "provider_subject", nullable = false, length = 255)
    private String providerSubject;

    @Column(name = "provider_email", length = 255)
    private String providerEmail;

    @Column(name = "linked_at", nullable = false, updatable = false)
    private Instant linkedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    protected OAuthAccount() {
    }

    private OAuthAccount(
            User user,
            String issuer,
            String provider,
            String providerSubject,
            String providerEmail) {
        this.user = user;
        this.issuer = Objects.requireNonNull(issuer);
        this.provider = provider;
        this.providerSubject = providerSubject;
        this.providerEmail = providerEmail;
    }

    public static OAuthAccount link(
            User user,
            String issuer,
            String provider,
            String providerSubject,
            String providerEmail) {
        if(issuer == null || issuer.isBlank()){
            throw new IllegalArgumentException("Issuer must not be blank");
        }
        if(provider == null || provider.isBlank()){
            throw new IllegalArgumentException("Provider must not be blank");
        }
        if(providerSubject == null || providerSubject.isBlank()){
            throw new IllegalArgumentException("Subject must not be blank");
        }
        return new OAuthAccount(user, issuer, provider, providerSubject, providerEmail);
    }

    public User getUser() {
        return user;
    }

    public String getIssuer() {
        return issuer;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderSubject() {
        return providerSubject;
    }

    public String getProviderEmail() {
        return providerEmail;
    }

    public Instant getLinkedAt() {
        return linkedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        linkedAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
