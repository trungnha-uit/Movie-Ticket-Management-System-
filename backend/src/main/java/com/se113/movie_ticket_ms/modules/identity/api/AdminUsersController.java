package com.se113.movie_ticket_ms.modules.identity.api;

import com.se113.movie_ticket_ms.modules.identity.application.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUsersController {
    private final AdminAccounts accounts;
    private final AdminAccountStatus statuses;
    private final StaffProvisioning staff;
    private final IdentityService identity;

    public AdminUsersController(AdminAccounts accounts, AdminAccountStatus statuses, StaffProvisioning staff,
            IdentityService identity) {
        this.accounts = accounts; this.statuses = statuses;
        this.staff = staff;
        this.identity = identity;
    }

    @GetMapping
    public ResponseEntity<AdminAccounts.Page> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size, @RequestParam(defaultValue = "") String q) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(accounts.list(page, size, q));
    }

    public record Update(@NotBlank String status) {}

    public record NewStaff(@NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}
    public record NewStaffPassword(@NotBlank @Size(max = 72) String newPassword) {}

    @PostMapping("/staff")
    public ResponseEntity<AdminAccounts.User> createStaff(@Valid @RequestBody NewStaff input,
            Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof AccountIdentity principal))
            throw new IdentityException(401, "UNAUTHENTICATED", "Sign in to continue.");
        var account = staff.create(input.fullName(), input.email(), input.password());
        LoggerFactory.getLogger(AdminUsersController.class).info("Admin {} provisioned Staff {}", principal.accountId(), account.id());
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(account);
    }

    @PostMapping("/staff/{id}/password-reset")
    public ResponseEntity<Map<String, String>> resetStaffPassword(@PathVariable UUID id,
            @Valid @RequestBody NewStaffPassword input, Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof AccountIdentity principal))
            throw new IdentityException(401, "UNAUTHENTICATED", "Sign in to continue.");
        identity.reissueStaffPassword(principal, id, input.newPassword());
        LoggerFactory.getLogger(AdminUsersController.class).info("Admin {} reset password for Staff {}", principal.accountId(), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("status", "STAFF_PASSWORD_RESET"));
    }

    @PostMapping("/{id}/status")
    public ResponseEntity<Map<String, String>> update(@PathVariable UUID id, @Valid @RequestBody Update input,
            Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof AccountIdentity principal))
            throw new IdentityException(401, "UNAUTHENTICATED", "Sign in to continue.");
        statuses.update(principal.accountId(), id, input.status());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("status", "UPDATED"));
    }
}
