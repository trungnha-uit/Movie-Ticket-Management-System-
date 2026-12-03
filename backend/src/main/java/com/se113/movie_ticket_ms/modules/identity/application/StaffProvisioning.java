package com.se113.movie_ticket_ms.modules.identity.application;

import com.se113.movie_ticket_ms.modules.identity.infrastructure.AdminAccountRepository;
import com.se113.movie_ticket_ms.modules.identity.infrastructure.IdentityRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffProvisioning {
    private final IdentityRepository identities;
    private final AdminAccountRepository accounts;
    private final PasswordEncoder passwords;

    public StaffProvisioning(IdentityRepository identities, AdminAccountRepository accounts, PasswordEncoder passwords) {
        this.identities = identities;
        this.accounts = accounts;
        this.passwords = passwords;
    }

    @Transactional
    public AdminAccounts.User create(String fullName, String email, String password) {
        IdentityService.validatePassword(password);
        var normalized = IdentityService.normalizeEmail(email);
        var hash = passwords.encode(password);
        identities.lockKeys("email:" + normalized);
        return accounts.insertStaff(fullName.strip(), normalized, hash).orElseThrow(() ->
            new IdentityException(409, "EMAIL_EXISTS", "This email is already registered."));
    }
}
