package vn.nitrogen.identity.service;

import org.springframework.dao.DataAccessException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.repository.OAuthAccountRepository;
import vn.nitrogen.platform.security.AccountResolver;

@Component
public class LearnerAccountResolver implements AccountResolver {

    private final OAuthAccountRepository oauthAccounts;

    public LearnerAccountResolver(OAuthAccountRepository oauthAccounts) {
        this.oauthAccounts = oauthAccounts;
    }

    @Override
    @Transactional(readOnly = true)
    public Resolution resolve(Jwt jwt) {
        String issuer = jwt.getClaimAsString(JwtClaimNames.ISS);
        String subject = jwt.getSubject();
        if (issuer == null || issuer.isBlank() || subject == null || subject.isBlank()) {
            return new Unknown();
        }
        try {
            return oauthAccounts.findWithUserByIssuerAndProviderSubject(issuer, subject)
                    .map(this::resolveAccount)
                    .orElseGet(Unknown::new);
        } catch (DataAccessException exception) {
            return new Unavailable();
        }
    }

    private Resolution resolveAccount(OAuthAccount account) {
        if (!account.getUser().isActive()) {
            return new Inactive();
        }
        return new Active(account.getUser().getId());
    }
}
