package vn.nitrogen.identity.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nitrogen.identity.domain.OAuthAccount;

public interface OAuthAccountRepository extends JpaRepository<OAuthAccount, UUID>{
    Optional<OAuthAccount> findByProviderAndProviderSubject(
            String provider,
            String providerSubject
    );
    boolean existsByProviderAndProviderSubject(
            String provider,
            String providerSubject
    );
    @EntityGraph(attributePaths = "user")
    Optional<OAuthAccount> findWithUserByIssuerAndProviderSubject(
            String issuer,
            String providerSubject
    );
    @EntityGraph(attributePaths = "user")
    List<OAuthAccount> findByIdGreaterThanOrderByIdAsc(UUID after, Limit limit);

    @EntityGraph(attributePaths = "user")
    List<OAuthAccount> findByUserIdAndProvider(UUID userId, String provider);

    boolean existsByIssuerAndProviderSubject(
            String issuer,
            String providerSubject
    );
}
