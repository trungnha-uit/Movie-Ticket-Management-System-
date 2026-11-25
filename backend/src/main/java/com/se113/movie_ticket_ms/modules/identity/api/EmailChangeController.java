package com.se113.movie_ticket_ms.modules.identity.api;

import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.modules.identity.application.EmailChanges;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityException;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/identity/email-change")
public class EmailChangeController {
    private final EmailChanges changes;
    private final IdentityService identity;
    private final SecurityContextRepository contexts;
    public EmailChangeController(EmailChanges changes, IdentityService identity, SecurityContextRepository contexts) {
        this.changes = changes; this.identity = identity; this.contexts = contexts;
    }
    public record Request(@NotBlank @Email @Size(max = 254) String newEmail) {}

    @ModelAttribute
    void noStore(HttpServletResponse response) { response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store"); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EmailChanges.Challenge request(@Valid @RequestBody Request input,
            @RequestHeader("Idempotency-Key") UUID key, Authentication authentication) {
        return changes.request(actor(authentication), key, input.newEmail());
    }

    @PostMapping("/resend")
    public EmailChanges.Challenge resend(@Valid @RequestBody IdentityController.Challenge input,
            @RequestHeader("Idempotency-Key") UUID key, Authentication authentication) {
        return changes.resend(actor(authentication), key, input.challengeId());
    }

    @PostMapping("/confirm")
    public EmailChanges.Changed confirm(@Valid @RequestBody IdentityController.Verify input,
            @RequestHeader("Idempotency-Key") UUID key, Authentication authentication,
            HttpServletRequest request, HttpServletResponse response) {
        UUID actor = actor(authentication);
        var result = changes.confirm(actor, key, input.challengeId(), input.code());
        var account = identity.current(actor);
        var auth = UsernamePasswordAuthenticationToken.authenticated(
            new AccountIdentity.SessionUser(actor, account.updatedAt()), null, authentication.getAuthorities());
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return result;
    }

    private UUID actor(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof AccountIdentity principal))
            throw new IdentityException(401, "UNAUTHENTICATED", "Sign in again.");
        return principal.accountId();
    }
}
