package com.se113.movie_ticket_ms.modules.booking;

import com.se113.movie_ticket_ms.modules.booking.api.BookingSettingsController;
import com.se113.movie_ticket_ms.modules.booking.api.BookingPolicyController;
import com.se113.movie_ticket_ms.modules.booking.application.BookingSettings;
import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityService;
import com.se113.movie_ticket_ms.modules.identity.domain.Account;
import com.se113.movie_ticket_ms.modules.identity.infrastructure.GoogleOidcUserService;
import com.se113.movie_ticket_ms.modules.identity.infrastructure.IdentitySecurity;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({BookingSettingsController.class, BookingPolicyController.class})
@Import({IdentitySecurity.class, com.se113.movie_ticket_ms.shared.api.RequestCorrelation.class})
class BookingSettingsSecurityTests {
    @Autowired MockMvc mvc;
    @MockitoBean BookingSettings settings;
    @MockitoBean IdentityService identity;
    @MockitoBean GoogleOidcUserService google;
    final UUID adminId = UUID.randomUUID();
    final String valid = """
        {"expectedVersion":1,"maxSeats":12,"holdMinutes":5,"bufferMinutes":7,"refundMinutes":180}
        """;
    RequestPostProcessor admin() {
        when(identity.current(adminId)).thenReturn(new Account(adminId, "admin@example.test", "hash", "Admin",
            "ADMIN", "ACTIVE", Instant.EPOCH, Instant.EPOCH));
        return authentication(new UsernamePasswordAuthenticationToken(new AccountIdentity.SessionUser(adminId, Instant.EPOCH),
            null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }
    @Test void anonymousDenied() throws Exception {
        mvc.perform(get("/api/v1/admin/settings")).andExpect(status().isUnauthorized())
            .andExpect(header().exists("X-Request-ID")).andExpect(jsonPath("$.requestId").isString());
        mvc.perform(put("/api/v1/admin/settings").with(csrf()).contentType("application/json").content(valid)).andExpect(status().isUnauthorized());
        verifyNoInteractions(settings);
    }
    @ParameterizedTest @ValueSource(strings = {"CUSTOMER", "CINEMA_STAFF"})
    void otherRolesDenied(String role) throws Exception {
        mvc.perform(get("/api/v1/admin/settings").with(user("actor").roles(role))).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/admin/settings").with(user("actor").roles(role)).with(csrf())
            .contentType("application/json").content(valid)).andExpect(status().isForbidden());
        verifyNoInteractions(settings);
    }
    @Test void csrfRequired() throws Exception {
        mvc.perform(put("/api/v1/admin/settings").with(admin()).contentType("application/json").content(valid)).andExpect(status().isForbidden());
        verifyNoInteractions(settings);
    }
    @ParameterizedTest @ValueSource(strings = {"0", "-1", "12.5", "12.0", "2147483648", "null", "\"12\"", "true", "1e1"})
    void invalidNumbersNeverReachPersistence(String number) throws Exception {
        mvc.perform(put("/api/v1/admin/settings").with(admin()).with(csrf()).contentType("application/json")
            .content(valid.replace("\"maxSeats\":12", "\"maxSeats\":" + number)))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SETTINGS"));
        verifyNoInteractions(settings);
    }
    @Test void missingOrExtraFieldsRejected() throws Exception {
        for (String body : List.of("{}", valid.replace("\"refundMinutes\":180", "\"changedBy\":\"forged\"")))
            mvc.perform(put("/api/v1/admin/settings").with(admin()).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(settings);
    }
    @Test void validWriteUsesSessionActorAndStaleWriteConflicts() throws Exception {
        var version = new BookingSettings.Version(2, 12, 5, 7, 180, Instant.EPOCH, adminId);
        when(settings.change(eq(adminId), eq(1L), any())).thenReturn(version).thenThrow(new BookingSettings.Conflict());
        mvc.perform(put("/api/v1/admin/settings").with(admin()).with(csrf()).contentType("application/json").content(valid))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.version").value(2)).andExpect(jsonPath("$.changedBy").value(adminId.toString()));
        mvc.perform(put("/api/v1/admin/settings").with(admin()).with(csrf()).contentType("application/json").content(valid))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SETTINGS_CONFLICT"));
    }
    @Test void readIsUncached() throws Exception {
        when(settings.current()).thenReturn(new BookingSettings.Version(1, 10, 10, 15, 180, Instant.EPOCH, null));
        String correlation = UUID.randomUUID().toString();
        mvc.perform(get("/api/v1/admin/settings").with(admin()).header("X-Request-ID", correlation)).andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store")).andExpect(header().string("X-Request-ID", correlation))
            .andExpect(jsonPath("$.refundMinutes").value(180));
    }
    @Test void anonymousSelectionReadExposesNoAdminAuditOrMutation() throws Exception {
        when(settings.current()).thenReturn(new BookingSettings.Version(2, 12, 5, 7, 60, Instant.EPOCH, adminId));
        mvc.perform(get("/api/v1/booking/settings")).andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.maxSeats").value(12)).andExpect(jsonPath("$.changedBy").doesNotExist());
        mvc.perform(put("/api/v1/booking/settings").with(csrf()).contentType("application/json").content(valid)).andExpect(status().isUnauthorized());
        verify(settings, never()).change(any(), anyLong(), any());
    }
    @Test void temporaryDatabaseFailureReturnsSanitizedRetryGuidance() throws Exception {
        when(settings.current()).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("private-connection-details"));
        mvc.perform(get("/api/v1/admin/settings").with(admin())).andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("SETTINGS_UNAVAILABLE"))
            .andExpect(jsonPath("$.requestId").isString())
            .andExpect(jsonPath("$.message").value("Settings are temporarily unavailable. Reload the current settings before trying again."));
    }
}
