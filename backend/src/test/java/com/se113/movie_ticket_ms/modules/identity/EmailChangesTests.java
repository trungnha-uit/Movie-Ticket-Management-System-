package com.se113.movie_ticket_ms.modules.identity;

import com.se113.movie_ticket_ms.modules.identity.application.*;
import com.se113.movie_ticket_ms.modules.identity.domain.Account;
import com.se113.movie_ticket_ms.modules.identity.infrastructure.*;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class EmailChangesTests {
    final IdentityRepository accounts = mock(IdentityRepository.class);
    final EmailChangeRepository repository = mock(EmailChangeRepository.class);
    final PasswordEncoder passwords = mock(PasswordEncoder.class);
    final IdentityMail mail = mock(IdentityMail.class);
    final EmailChanges service = new EmailChanges(accounts, repository, passwords, mail);
    final UUID actor = UUID.randomUUID(), challenge = UUID.randomUUID();
    final Instant created = Instant.parse("2026-11-25T00:00:00Z");
    @BeforeEach void fixture() {
        when(accounts.byId(actor)).thenReturn(Optional.of(new Account(actor, "old@example.test", "hash", "Customer", "CUSTOMER", "ACTIVE", created, created)));
        when(repository.challenge(challenge)).thenReturn(Optional.of(new IdentityRepository.Challenge(challenge, actor, "new@example.test", "hash", created.plusSeconds(600), created, 0, false)));
        when(passwords.matches(anyString(), anyString())).thenReturn(true);
        when(passwords.encode(anyString())).thenReturn("hash");
    }
    @ParameterizedTest @ValueSource(longs = {599, 600, 601})
    void confirmationUsesStrictServerExpiry(long second) {
        when(accounts.now()).thenReturn(created.plusSeconds(second));
        if (second < 600) {
            assertEquals("new@example.test", service.confirm(actor, UUID.randomUUID(), challenge, "123456").email());
            verify(repository).complete(any(), eq(created.plusSeconds(second)));
        } else {
            assertEquals("EXPIRED_VERIFICATION_CODE", assertThrows(IdentityException.class, () -> service.confirm(actor, UUID.randomUUID(), challenge, "123456")).code());
            verify(repository, never()).complete(any(), any());
        }
    }
    @ParameterizedTest @ValueSource(longs = {59, 60, 61})
    void resendUsesInclusiveSixtySecondBoundary(long second) {
        when(accounts.now()).thenReturn(created.plusSeconds(second));
        if (second < 60) {
            assertEquals(429, assertThrows(IdentityException.class, () -> service.resend(actor, UUID.randomUUID(), challenge)).status());
            verifyNoInteractions(mail);
        } else {
            var result = service.resend(actor, UUID.randomUUID(), challenge);
            assertEquals(created.plusSeconds(second + 600), result.expiresAt());
            verify(mail).verification(eq("new@example.test"), matches("[0-9]{6}"));
        }
    }
    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void roleChecksAlsoProtectConfirmAndResend(String role) {
        when(accounts.byId(actor)).thenReturn(Optional.of(new Account(actor, "old@example.test", "hash", "Provisioned", role, "ACTIVE", created, created)));
        assertEquals(403, assertThrows(IdentityException.class, () -> service.confirm(actor, UUID.randomUUID(), challenge, "123456")).status());
        assertEquals(403, assertThrows(IdentityException.class, () -> service.resend(actor, UUID.randomUUID(), challenge)).status());
        verify(repository, never()).complete(any(), any());
        verify(repository, never()).issue(any(), any(), any(), any(), any());
        verifyNoInteractions(mail);
    }
}
