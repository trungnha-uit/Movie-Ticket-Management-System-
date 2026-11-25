package com.se113.movie_ticket_ms.modules.identity;

import com.se113.movie_ticket_ms.modules.identity.application.IdentityException;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityMail;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityService;
import com.se113.movie_ticket_ms.modules.identity.domain.Account;
import com.se113.movie_ticket_ms.modules.identity.infrastructure.IdentityRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IdentityGoogleRoleTests {
    final IdentityRepository accounts = mock(IdentityRepository.class);
    final IdentityService identity = new IdentityService(accounts, mock(PasswordEncoder.class), mock(IdentityMail.class));
    Account provisioned(String role) { return new Account(UUID.randomUUID(), "provisioned@example.test", "hash", "Provisioned", role, "ACTIVE", Instant.EPOCH, Instant.EPOCH); }

    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void existingGoogleLinkCannotSignInAsProvisionedRole(String role) {
        var account = provisioned(role);
        when(accounts.byGoogleSubject("subject")).thenReturn(Optional.of(account));
        assertUnavailable(() -> identity.google("subject", account.email(), "Google", true, null));
    }
    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void provisionedAccountCannotLinkGoogle(String role) {
        var account = provisioned(role);
        when(accounts.byId(account.id())).thenReturn(Optional.of(account));
        assertUnavailable(() -> identity.google("subject", account.email(), "Google", true, account.id()));
    }
    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void matchingProvisionedEmailRejectsGoogleInsteadOfInvitingLink(String role) {
        var account = provisioned(role);
        when(accounts.byEmail(account.email())).thenReturn(Optional.of(account));
        assertUnavailable(() -> identity.google("subject", account.email(), "Google", true, null));
    }
    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void provisionedLegacyLinkCannotBeUsedEvenWithExplicitLinkIntent(String role) {
        var account = provisioned(role);
        when(accounts.byGoogleSubject("subject")).thenReturn(Optional.of(account));
        assertUnavailable(() -> identity.google("subject", account.email(), "Google", true, account.id()));
    }
    void assertUnavailable(org.junit.jupiter.api.function.Executable action) {
        assertEquals("ACCOUNT_UNAVAILABLE", assertThrows(IdentityException.class, action).code());
        verify(accounts, never()).create(any(), any(), any(), anyBoolean(), any());
        verify(accounts, never()).linkGoogle(any(), any());
    }
}
