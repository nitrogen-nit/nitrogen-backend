package vn.nitrogen.identity.web;

import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.nitrogen.identity.dto.AccountState;
import vn.nitrogen.identity.dto.AccountStatePage;
import vn.nitrogen.identity.service.AccountStateService;
import vn.nitrogen.platform.security.access.InternalAccountReadEndpoint;

/**
 * API nội bộ cho bản sao tài khoản ở service khác; gateway không được mở {@code /internal/**}.
 * Contract: {@code contracts/openapi/learner-internal-api.yaml}.
 */
@RestController
@Profile("web")
@RequestMapping("/internal/v1/accounts")
public class InternalAccountController {

    private final AccountStateService accounts;

    public InternalAccountController(AccountStateService accounts) {
        this.accounts = accounts;
    }

    @InternalAccountReadEndpoint
    @GetMapping("/lookup")
    public AccountState lookup(@RequestParam String issuer, @RequestParam String subject) {
        return accounts.lookup(issuer, subject);
    }

    @InternalAccountReadEndpoint
    @GetMapping
    public AccountStatePage page(
            @RequestParam(required = false) UUID after,
            @RequestParam(defaultValue = "500") int limit) {
        return accounts.page(after, limit);
    }
}
