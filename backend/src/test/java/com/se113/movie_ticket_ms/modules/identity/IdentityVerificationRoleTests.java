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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class IdentityVerificationRoleTests {
    @ParameterizedTest @CsvSource({"ADMIN,ACTIVE", "ADMIN,PENDING_VERIFICATION", "CINEMA_STAFF,ACTIVE", "CINEMA_STAFF,PENDING_VERIFICATION"})
    void provisionedRolesCannotRedeemOrResendRegistrationChallenges(String role, String status) {
        var accounts = mock(IdentityRepository.class);
        var passwords = mock(PasswordEncoder.class);
        var mail = mock(IdentityMail.class);
        var identity = new IdentityService(accounts, passwords, mail);
        UUID id = UUID.randomUUID(), challengeId = UUID.randomUUID();
        var account = new Account(id, "provisioned@example.test", "hash", "Provisioned", role, status, null, Instant.EPOCH);
        var challenge = new IdentityRepository.Challenge(challengeId, id, account.email(), "hash", Instant.EPOCH.plusSeconds(600), Instant.EPOCH.minusSeconds(60), 0, false);
        when(accounts.challenge(challengeId)).thenReturn(Optional.of(challenge));
        when(accounts.byId(id)).thenReturn(Optional.of(account));
        when(accounts.now()).thenReturn(Instant.EPOCH);
        when(passwords.matches("123456", "hash")).thenReturn(true);
        assertEquals("INVALID_VERIFICATION_CODE", assertThrows(IdentityException.class, () -> identity.verify(challengeId, "123456")).code());
        assertEquals("INVALID_VERIFICATION_CODE", assertThrows(IdentityException.class, () -> identity.resend(challengeId)).code());
        verify(accounts, never()).activate(any(), any());
        verify(accounts, never()).challenge(any(), any(), any(), any());
        verifyNoInteractions(mail);
    }
}
