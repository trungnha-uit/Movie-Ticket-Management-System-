package com.se113.movie_ticket_ms.modules.booking;

import com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named="TEST_DB_URL", matches="jdbc:postgresql://127\\.0\\.0\\.1:15433/g11_[a-f0-9]{12}_source")
class G11ArchiveLookupTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    final JsonMapper json = JsonMapper.builder().build();

    @Test void adminOnlyLookupAndIdempotentRetrievalRequestOnVerifiedPackage() throws Exception {
        UUID booking = jdbc.queryForObject("select booking_id from movie_app.transaction_archive_index where state='VERIFIED'", UUID.class);
        String path = "/api/v1/admin/bookings/" + booking;
        var admin = principal("ADMIN");
        mvc.perform(get(path + "/archive-index").with(principal("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get(path + "/archive-index").with(admin)).andExpect(status().isOk())
            .andExpect(jsonPath("$.state").value("VERIFIED")).andExpect(jsonPath("$.objectUri").doesNotExist());
        UUID key = UUID.randomUUID();
        mvc.perform(post(path + "/archive-retrieval").with(admin).header("Idempotency-Key", key)).andExpect(status().isForbidden());
        var created = mvc.perform(post(path + "/archive-retrieval").with(admin).with(csrf()).header("Idempotency-Key", key))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var replay = mvc.perform(post(path + "/archive-retrieval").with(admin).with(csrf()).header("Idempotency-Key", key))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertEquals(json.readTree(created), json.readTree(replay));
        var data = json.readTree(created);
        assertEquals(Duration.ofHours(24), Duration.between(Instant.parse(data.path("requestedAt").asText()),
            Instant.parse(data.path("dueAt").asText())));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.archive_retrieval_requests where id=?", Integer.class, key));
    }

    private RequestPostProcessor principal(String role) {
        UUID id = jdbc.queryForObject("select id from movie_app.users where role=? and status='ACTIVE' order by id limit 1", UUID.class, role);
        var version = jdbc.queryForObject("select updated_at from movie_app.users where id=?", Timestamp.class, id).toInstant();
        return authentication(new UsernamePasswordAuthenticationToken(new AccountIdentity.SessionUser(id, version),
            null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }
}
