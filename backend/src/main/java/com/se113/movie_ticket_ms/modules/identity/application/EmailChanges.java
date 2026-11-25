package com.se113.movie_ticket_ms.modules.identity.application;

import com.se113.movie_ticket_ms.modules.identity.domain.Account;
import com.se113.movie_ticket_ms.modules.identity.infrastructure.EmailChangeRepository;
import com.se113.movie_ticket_ms.modules.identity.infrastructure.IdentityRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class EmailChanges {
    private final IdentityRepository accounts;
    private final EmailChangeRepository changes;
    private final PasswordEncoder passwords;
    private final IdentityMail mail;
    private final SecureRandom random = new SecureRandom();
    private final JsonMapper json = JsonMapper.builder().build();

    public EmailChanges(IdentityRepository accounts, EmailChangeRepository changes, PasswordEncoder passwords, IdentityMail mail) {
        this.accounts = accounts; this.changes = changes; this.passwords = passwords; this.mail = mail;
    }

    public record Challenge(UUID challengeId, String targetEmail, Instant expiresAt, Instant resendAvailableAt, int remainingAttempts) {}
    public record Changed(UUID customerId, String email, Instant changedAt) {}
    public record Completion(Changed result, Account account) {}

    @Transactional(noRollbackFor = IdentityException.InvalidCode.class)
    public Completion completeForSession(UUID actor, UUID key, UUID challengeId, String code) {
        var result = confirm(actor, key, challengeId, code);
        // Capture the refreshed session version while the Customer row is still locked.
        // A subsequent password reset/status change must invalidate this version.
        return new Completion(result, accounts.byId(actor).orElseThrow());
    }

    @Transactional
    public Challenge request(UUID actor, UUID key, String target) {
        target = IdentityService.normalizeEmail(target);
        if (target.length() > 254 || !target.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
            throw new IdentityException(400, "INVALID_EMAIL", "Enter a valid new email.");
        accounts.lockKeys("email:" + target);
        var account = customer(actor);
        var replay = replay(actor, key, "REQUEST", target, Challenge.class);
        if (replay != null) return replay;
        unique(target);
        return issue(account, key, "REQUEST", target, target);
    }

    @Transactional
    public Challenge resend(UUID actor, UUID key, UUID challengeId) {
        var original = owned(actor, challengeId);
        accounts.lockKeys("email:" + original.email());
        var account = customer(actor);
        var replay = replay(actor, key, "RESEND", challengeId.toString(), Challenge.class);
        if (replay != null) return replay;
        var challenge = open(actor, challengeId);
        if (accounts.now().isBefore(challenge.createdAt().plusSeconds(60)))
            throw new IdentityException(429, "RESEND_TOO_EARLY", "Wait sixty seconds before requesting another code.");
        unique(challenge.email());
        return issue(account, key, "RESEND", challengeId.toString(), challenge.email());
    }

    @Transactional(noRollbackFor = IdentityException.InvalidCode.class)
    public Changed confirm(UUID actor, UUID key, UUID challengeId, String code) {
        var original = owned(actor, challengeId);
        accounts.lockKeys("email:" + original.email());
        customer(actor);
        String payload = challengeId + ":" + code;
        var replay = replay(actor, key, "CONFIRM", payload, Changed.class);
        if (replay != null) return replay;
        var challenge = open(actor, challengeId);
        var now = accounts.now();
        if (!now.isBefore(challenge.expiresAt()))
            throw new IdentityException(400, "EXPIRED_VERIFICATION_CODE", "The verification code has expired. Request a new code.");
        if (challenge.failures() >= 5)
            throw new IdentityException(429, "TOO_MANY_ATTEMPTS", "Request a new verification code.");
        if (code == null || !code.matches("[0-9]{6}") || !passwords.matches(evidence(actor, challenge.email(), code), challenge.hash())) {
            accounts.failedCode(challengeId);
            record(actor, key, "CONFIRM", payload, java.util.Map.of("error", "INVALID_VERIFICATION_CODE"));
            throw new IdentityException.InvalidCode();
        }
        unique(challenge.email());
        changes.complete(challenge, now);
        var result = new Changed(actor, challenge.email(), now);
        record(actor, key, "CONFIRM", payload, result);
        return result;
    }

    private Challenge issue(Account account, UUID key, String kind, String payload, String target) {
        var now = accounts.now();
        UUID id = UUID.randomUUID();
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        changes.issue(id, account.id(), target, passwords.encode(evidence(account.id(), target, code)), now);
        mail.verification(target, code); // Dispatch failure rolls back supersession, challenge and retry result.
        var result = new Challenge(id, target, now.plusSeconds(600), now.plusSeconds(60), 5);
        record(account.id(), key, kind, payload, result);
        return result;
    }

    private Account customer(UUID actor) {
        var account = accounts.byId(actor).orElseThrow(() -> new IdentityException(401, "UNAUTHENTICATED", "Sign in again."));
        if (!account.active() || account.emailVerifiedAt() == null || !"CUSTOMER".equals(account.role()))
            throw new IdentityException(403, "ACCESS_DENIED", "Only active verified Customers can change email.");
        return account;
    }

    private IdentityRepository.Challenge owned(UUID actor, UUID id) {
        return changes.challenge(id).filter(c -> c.userId().equals(actor))
            .orElseThrow(() -> new IdentityException(404, "CHALLENGE_NOT_FOUND", "The email-change challenge is unavailable."));
    }

    private IdentityRepository.Challenge open(UUID actor, UUID id) {
        var challenge = owned(actor, id); // Re-read after locking the account, serializing resend/confirm.
        if (challenge.closed()) throw new IdentityException(400, "INVALID_VERIFICATION_CODE", "This code has already been used or replaced.");
        return challenge;
    }

    private void unique(String target) {
        if (accounts.byEmail(target).isPresent())
            throw new IdentityException(409, "EMAIL_EXISTS", "This email is already registered. Choose a different address.");
    }

    private <T> T replay(UUID actor, UUID key, String kind, String payload, Class<T> type) {
        if (key == null) throw new IdentityException(400, "IDEMPOTENCY_KEY_REQUIRED", "Supply an operation key.");
        var operation = changes.operation(actor, key).orElse(null);
        if (operation == null) return null;
        if (!kind.equals(operation.kind()) || !passwords.matches(digest(payload), operation.hash()))
            throw new IdentityException(409, "IDEMPOTENCY_CONFLICT", "This operation key was already used with different input.");
        if (json.readTree(operation.result()).has("error")) throw new IdentityException.InvalidCode();
        return json.readValue(operation.result(), type);
    }

    private void record(UUID actor, UUID key, String kind, String payload, Object result) {
        // BCrypt over SHA-256 avoids BCrypt's 72-byte limit and protects low-entropy code fingerprints.
        changes.record(actor, key, kind, passwords.encode(digest(payload)), json.writeValueAsString(result));
    }

    private static String evidence(UUID actor, String target, String code) { return digest("EMAIL_CHANGE:" + actor + ":" + target + ":" + code); }
    private static String digest(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
