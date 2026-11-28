package com.se113.movie_ticket_ms.modules.catalog;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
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
@EnabledIfEnvironmentVariable(named="G3_TEST_DB_URL", matches="jdbc:postgresql://127\\.0\\.0\\.1:15433/g3_tests")
class G3IntegrationTests {
    @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("G3_TEST_DB_URL"));
        r.add("spring.datasource.username", () -> "g1_tests");
        r.add("spring.datasource.password", () -> "g1_tests_local_only");
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    UUID movie, hall, screening;
    String payload(String title, String duration) {
        return """
            {"title":"%s","slug":"edited-movie","description":"Updated synopsis","durationMinutes":%s,
            "ageRating":"P","posterUrl":"https://example.test/poster.png","genres":["Drama"],"releaseDate":null}
            """.formatted(title, duration);
    }
    @BeforeAll static void schema(@Autowired JdbcTemplate jdbc) throws Exception {
        assertEquals("g3_tests", jdbc.queryForObject("select current_database()", String.class));
        if (Boolean.FALSE.equals(jdbc.queryForObject("select exists(select 1 from pg_namespace where nspname='movie_app')", Boolean.class))) {
            try (var paths = java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/db/migration"))) {
                for (var p : paths.filter(p -> p.toString().endsWith(".sql")).sorted().toList()) jdbc.execute(java.nio.file.Files.readString(p));
            }
        }
    }
    @BeforeEach void fixture() throws Exception {
        jdbc.execute("truncate movie_app.users, movie_app.movies, movie_app.locations, movie_app.seat_layouts cascade");
        UUID customer = jdbc.queryForObject("insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at) values ('g3@example.test','synthetic-unusable-hash','Fixture','CUSTOMER','ACTIVE',now()) returning id", UUID.class);
        String purchase = new ClassPathResource("g2-purchase.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute(purchase.formatted(customer));
        movie = jdbc.queryForObject("select id from movie_app.movies", UUID.class);
        hall = jdbc.queryForObject("select id from movie_app.halls", UUID.class);
        screening = jdbc.queryForObject("select id from movie_app.showtimes", UUID.class);
    }
    @Test void editKeepsHistoricalSnapshotAndInvalidDurationRollsBack() throws Exception {
        String before = jdbc.queryForObject("select ticket_details_snapshot::text from movie_app.tickets", String.class);
        mvc.perform(put("/api/v1/admin/movies/"+movie).with(user("admin").roles("ADMIN")).with(csrf())
            .contentType("application/json").content(payload("Edited title", "100"))).andExpect(status().isOk());
        assertEquals(before, jdbc.queryForObject("select ticket_details_snapshot::text from movie_app.tickets", String.class));
        mvc.perform(put("/api/v1/admin/movies/"+movie).with(user("admin").roles("ADMIN")).with(csrf())
            .contentType("application/json").content(payload("Must rollback", "140"))).andExpect(status().isConflict());
        assertEquals("Edited title", jdbc.queryForObject("select title from movie_app.movies", String.class));
        mvc.perform(put("/api/v1/admin/movies/"+movie).with(user("admin").roles("ADMIN")).with(csrf())
            .contentType("application/json").content(payload("Must rollback", "1.5"))).andExpect(status().isBadRequest());
        assertEquals(100, jdbc.queryForObject("select duration_minutes from movie_app.movies", Integer.class));
    }
    @Test void archiveRejectsFutureIncludingDraftAndKeepsPurchaseHistory() throws Exception {
        mvc.perform(post("/api/v1/admin/movies/"+movie+"/archive").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isConflict());
        // A second movie with a draft screening is still future, even without purchases.
        UUID other = jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values ('draft','Draft','Draft',60,'P','https://example.test/p.png') returning id", UUID.class);
        UUID draft = jdbc.queryForObject("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status) values (?,?,now()+interval '1 day',100,'DRAFT') returning id", UUID.class, other, hall);
        mvc.perform(post("/api/v1/admin/movies/"+other+"/archive").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isConflict());
        jdbc.update("delete from movie_app.showtimes where id=?", draft);
        mvc.perform(post("/api/v1/admin/movies/"+other+"/archive").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ARCHIVED"));
        assertThrows(Exception.class, () -> jdbc.update("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price) values (?,?,now()+interval '1 day',100)", other, hall));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.tickets", Integer.class));
    }
    @Test void durationOverlapRejectsWholeEditAndRetainsCapturedBuffer() throws Exception {
        UUID other = jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values ('other','Other','Other',60,'P','https://example.test/p.png') returning id", UUID.class);
        jdbc.update("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price) values (?,?,now()+interval '1 day',100)", other, hall);
        jdbc.update("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price) values (?,?,now()+interval '1 day 75 minutes',100)", other, hall);
        var before = jdbc.queryForList("select ends_at,buffer_ends_at,captured_movie_gap from movie_app.showtimes where movie_id=? order by starts_at", other);
        mvc.perform(put("/api/v1/admin/movies/"+other).with(user("admin").roles("ADMIN")).with(csrf())
            .contentType("application/json").content(payload("Overlap", "61"))).andExpect(status().isConflict());
        assertEquals(before, jdbc.queryForList("select ends_at,buffer_ends_at,captured_movie_gap from movie_app.showtimes where movie_id=? order by starts_at", other));
        mvc.perform(put("/api/v1/admin/movies/"+other).with(user("admin").roles("ADMIN")).with(csrf())
            .contentType("application/json").content(payload("Boundary", "60"))).andExpect(status().isOk());
    }
    @Test void adminAuthorizationCsrfAndMissingMovie() throws Exception {
        for (String role : List.of("CUSTOMER","CINEMA_STAFF")) {
            mvc.perform(put("/api/v1/admin/movies/"+movie).with(user("actor").roles(role)).with(csrf()).contentType("application/json").content(payload("Denied", "100"))).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/admin/movies/"+movie+"/archive").with(user("actor").roles(role)).with(csrf())).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/admin/movies/"+movie+"/archive").with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/movies/"+UUID.randomUUID()+"/archive").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isNotFound());
    }
    @Test void anonymousCatalogReadsAdminCreationSearchGenreAndArchive() throws Exception {
        String result = mvc.perform(post("/api/v1/admin/movies").with(user("admin").roles("ADMIN")).with(csrf())
            .contentType("application/json").content(payload("Public catalog film", "120"))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var body = tools.jackson.databind.json.JsonMapper.builder().build().readTree(result);
        String id = body.get("id").asText();
        mvc.perform(get("/api/v1/movies").param("search","PUBLIC catalog").param("genre","drama")).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/api/v1/movies/"+id)).andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Public catalog film"));
        mvc.perform(get("/api/v1/movies/edited-movie")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/genres")).andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Drama"));
        mvc.perform(get("/api/v1/movies?genre=missing")).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/v1/movies?size=101")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/movies/"+id+"/archive").with(user("admin").roles("ADMIN")).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/movies/"+id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/movies/unknown-movie")).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/movies?search=Public")).andExpect(jsonPath("$.total").value(0));
    }
}

