package com.se113.movie_ticket_ms.modules.booking;

import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityService;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "G1_TEST_DB_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:15433/g1_tests")
class BookingSettingsHttpIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired IdentityService identity;
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("G1_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> "g1_tests");
        registry.add("spring.datasource.password", () -> "g1_tests_local_only");
    }
    @BeforeAll static void setup() throws Exception { BookingSettingsPersistenceTests.setup(); }
    @Test void sessionAdminPublishesAtomicallyThroughHttpAndRealDatabase() throws Exception {
        var account = identity.current(BookingSettingsPersistenceTests.admin);
        var actor = new UsernamePasswordAuthenticationToken(new AccountIdentity.SessionUser(account.id(), account.updatedAt()),
            null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        var repo = BookingSettingsPersistenceTests.repository;
        long version = repo.current(false).version();
        String payload = """
            {"expectedVersion":%d,"maxSeats":51,"holdMinutes":61,"bufferMinutes":181,"refundMinutes":10081}
            """.formatted(version);
        mvc.perform(put("/api/v1/admin/settings").with(authentication(actor)).with(csrf())
                .contentType("application/json").content(payload))
            .andExpect(status().isOk()).andExpect(jsonPath("$.maxSeats").value(51))
            .andExpect(jsonPath("$.changedBy").value(account.id().toString()));
        var after = repo.current(false);
        assertTrue(after.version() > version);
        mvc.perform(put("/api/v1/admin/settings").with(authentication(actor)).with(csrf())
                .contentType("application/json").content(payload))
            .andExpect(status().isConflict());
        mvc.perform(put("/api/v1/admin/settings").with(authentication(actor)).with(csrf())
                .contentType("application/json").content(payload.replace("\"holdMinutes\":61", "\"holdMinutes\":0")))
            .andExpect(status().isBadRequest());
        assertEquals(after, repo.current(false));
        mvc.perform(get("/api/v1/admin/settings").with(authentication(actor)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(after.version()));
        mvc.perform(get("/api/v1/booking/settings"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.maxSeats").value(51))
            .andExpect(jsonPath("$.changedBy").doesNotExist());
    }
}
