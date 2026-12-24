package vn.nitrogen.identity.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.nitrogen.identity.dto.AccountStatusFilter;
import vn.nitrogen.identity.dto.AdminUserDetail;
import vn.nitrogen.identity.dto.AdminUserPage;
import vn.nitrogen.identity.dto.AdminUserSummary;
import vn.nitrogen.identity.dto.AssignableRole;
import vn.nitrogen.identity.dto.ChangeAccountStatusRequest;
import vn.nitrogen.identity.service.AdminUserService;
import vn.nitrogen.platform.security.NitrogenPrincipal;
import vn.nitrogen.platform.security.access.AdminEndpoint;

/** Quản trị tài khoản (NIT-111). Gọi lại một lệnh đã xong không đổi gì và không ghi thêm audit. */
@RestController
@Profile("web")
@AdminEndpoint
@RequestMapping("/api/v1/admin/users")
public class AdminUserController {

    private final AdminUserService users;

    public AdminUserController(AdminUserService users) {
        this.users = users;
    }

    @GetMapping
    public AdminUserPage search(
            @RequestParam(defaultValue = "") @Size(max = 255) String query,
            @RequestParam(required = false) AccountStatusFilter status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return users.search(query, status, page, size);
    }

    @GetMapping("/{userId}")
    public AdminUserDetail get(@PathVariable UUID userId) {
        return users.get(userId);
    }

    @PostMapping("/{userId}/lock")
    public AdminUserSummary lock(
            @AuthenticationPrincipal NitrogenPrincipal actor,
            @PathVariable UUID userId,
            @Valid @RequestBody ChangeAccountStatusRequest request) {
        return users.lock(actor, userId, request.reason());
    }

    @PostMapping("/{userId}/unlock")
    public AdminUserSummary unlock(
            @AuthenticationPrincipal NitrogenPrincipal actor,
            @PathVariable UUID userId,
            @Valid @RequestBody ChangeAccountStatusRequest request) {
        return users.unlock(actor, userId, request.reason());
    }

    @PutMapping("/{userId}/roles/{role}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void grantRole(
            @AuthenticationPrincipal NitrogenPrincipal actor,
            @PathVariable UUID userId,
            @PathVariable AssignableRole role) {
        users.grantRole(actor, userId, role);
    }

    @DeleteMapping("/{userId}/roles/{role}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeRole(
            @AuthenticationPrincipal NitrogenPrincipal actor,
            @PathVariable UUID userId,
            @PathVariable AssignableRole role) {
        users.revokeRole(actor, userId, role);
    }
}
