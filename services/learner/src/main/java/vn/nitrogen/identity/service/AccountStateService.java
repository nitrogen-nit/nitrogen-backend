package vn.nitrogen.identity.service;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.nitrogen.common.error.BusinessException;
import vn.nitrogen.common.error.ErrorCode;
import vn.nitrogen.identity.domain.OAuthAccount;
import vn.nitrogen.identity.dto.AccountState;
import vn.nitrogen.identity.dto.AccountStatePage;
import vn.nitrogen.identity.repository.OAuthAccountRepository;

/** Đọc trạng thái tài khoản theo {@code (iss, sub)} cho bản sao ở service khác. */
@Service
@Transactional(readOnly = true)
public class AccountStateService {

    static final int MAX_PAGE_SIZE = 1000;
    private static final UUID BEFORE_FIRST = new UUID(0L, 0L);

    private final OAuthAccountRepository oauthAccounts;

    public AccountStateService(OAuthAccountRepository oauthAccounts) {
        this.oauthAccounts = oauthAccounts;
    }

    public AccountState lookup(String issuer, String subject) {
        return oauthAccounts.findWithUserByIssuerAndProviderSubject(issuer, subject)
                .map(AccountStateService::toState)
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCOUNT_NOT_FOUND,
                        ErrorCode.ACCOUNT_NOT_FOUND.status(), "No account is linked to this identity."));
    }

    /** Phân trang theo khoá {@code oauth_accounts.id} nên không lệch khi có dòng mới chen vào. */
    public AccountStatePage page(UUID after, int limit) {
        int size = Math.clamp(limit, 1, MAX_PAGE_SIZE);
        List<OAuthAccount> accounts = oauthAccounts.findByIdGreaterThanOrderByIdAsc(
                after == null ? BEFORE_FIRST : after, Limit.of(size));
        UUID nextCursor = accounts.size() < size ? null : accounts.getLast().getId();
        return new AccountStatePage(accounts.stream().map(AccountStateService::toState).toList(), nextCursor);
    }

    private static AccountState toState(OAuthAccount account) {
        var user = account.getUser();
        return new AccountState(user.getId(), account.getIssuer(), account.getProviderSubject(),
                user.getStatus().name(), user.getRowVersion());
    }
}
