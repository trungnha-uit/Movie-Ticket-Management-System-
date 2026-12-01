package com.se113.movie_ticket_ms.modules.catalog;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
                for (var p : paths.filter(p -> p.toString().endsWith(".sql")).sorted(Comparator.comparingInt(p->Integer.parseInt(p.getFileName().toString().split("__")[0].substring(1)))).toList()) jdbc.execute(java.nio.file.Files.readString(p));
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
        String requestId="11111111-1111-1111-1111-111111111111";
        mvc.perform(get("/api/v1/movies/unknown-movie").header("X-Request-ID",requestId)).andExpect(status().isNotFound())
            .andExpect(header().string("X-Request-ID",requestId)).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.requestId").value(requestId));
        mvc.perform(get("/api/v1/movies").param("page","bad")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_CATALOG_QUERY"));
        mvc.perform(get("/api/v1/movies?search=Public")).andExpect(jsonPath("$.total").value(0));
    }
    tools.jackson.databind.JsonNode body(org.springframework.test.web.servlet.MvcResult result) throws Exception {
        return tools.jackson.databind.json.JsonMapper.builder().build().readTree(result.getResponse().getContentAsString());
    }
    org.springframework.test.web.servlet.MvcResult create(String type,String payload,int status) throws Exception {
        return mvc.perform(post("/api/v1/admin/"+type).with(user("admin").roles("ADMIN")).with(csrf())
            .contentType("application/json").content(payload)).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().is(status)).andReturn();
    }
    UUID layout(String name,int count) {
        UUID id=jdbc.queryForObject("insert into movie_app.seat_layouts(name) values (?) returning id",UUID.class,name);
        for(int n=1;n<=count;n++)jdbc.update("insert into movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y) values (?,?,'A',?,?,0)",id,"A"+n,n,n);
        return id;
    }
    @Test void adminManagesHierarchyAndMaterializesExactPredefinedSeats() throws Exception {
        String location=body(create("locations","{\"name\":\"Test district\",\"code\":\"test-district\"}",201)).get("id").asText();
        String cinema=body(create("cinemas","""
            {"locationId":"%s","name":"Test cinema","address":"Test address","opensBeforeMinutes":0,"closesAfterMinutes":0}
            """.formatted(location),201)).get("id").asText();
        UUID layout=layout("Two-seat template",2);
        var room=body(create("halls","""
            {"cinemaId":"%s","layoutId":"%s","name":"Test Hall"}
            """.formatted(cinema,layout),201));
        assertEquals(2,room.get("seatCount").asInt());
        UUID id=UUID.fromString(room.get("id").asText());
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.seats s join movie_app.seat_layout_positions p on p.id=s.seat_layout_position_id and p.seat_layout_id=s.seat_layout_id and p.seat_code=s.seat_code where s.hall_id=?",Integer.class,id));
        UUID replacement=layout("Three-seat template",3);
        mvc.perform(put("/api/v1/admin/halls/"+id+"/layout").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
            .content("{\"cinemaId\":\""+cinema+"\",\"layoutId\":\""+replacement+"\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.seatCount").value(3));
        mvc.perform(put("/api/v1/admin/halls/"+id+"/layout").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
            .content("{\"cinemaId\":\""+UUID.randomUUID()+"\",\"layoutId\":\""+layout+"\"}")).andExpect(status().isConflict());
        assertEquals(3,jdbc.queryForObject("select count(*) from movie_app.seats where hall_id=?",Integer.class,id));
        mvc.perform(get("/api/v1/cinemas").param("locationId",location)).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(cinema));
        mvc.perform(get("/api/v1/cinemas/"+cinema+"/halls")).andExpect(status().isOk()).andExpect(jsonPath("$[0].seatCount").value(3));
        mvc.perform(get("/api/v1/movies").param("locationId",location)).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        jdbc.update("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price) values (?,?,now()+interval '1 day',100)",movie,id);
        mvc.perform(get("/api/v1/movies").param("locationId",location)).andExpect(jsonPath("$.total").value(1));
    }
    @Test void adminsCreateSparseLayoutsAndMaterializeOnlySelectedSeats() throws Exception {
        var input = """
            {"name":"Sparse layout","seats":["M13","A3","A1"]}
            """;
        for (String role : List.of("CUSTOMER", "CINEMA_STAFF")) {
            mvc.perform(post("/api/v1/admin/layouts").with(user("actor").roles(role)).with(csrf())
                .contentType("application/json").content(input)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/admin/layouts").with(user("admin").roles("ADMIN"))
            .contentType("application/json").content(input)).andExpect(status().isForbidden());
        for (String invalid : List.of("[]", "[\"A1\",\"A1\"]", "[\"N1\"]", "[\"A14\"]", "[null]")) {
            create("layouts", "{\"name\":\"Invalid\",\"seats\":" + invalid + "}", 400);
        }
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.seat_layouts where name in ('Invalid','Sparse layout')", Integer.class));
        var layout = body(create("layouts", input, 201));
        create("layouts", input.replace("M13", "M12"), 409);

        UUID layoutId = UUID.fromString(layout.get("id").asText());
        UUID cinema = jdbc.queryForObject("select cinema_id from movie_app.halls where id=?", UUID.class, hall);
        var room = body(create("halls", """
            {"cinemaId":"%s","layoutId":"%s","name":"Sparse Hall"}
            """.formatted(cinema, layoutId), 201));
        assertEquals(3, room.get("seatCount").asInt());
        assertEquals(List.of("A1:0:0", "A3:2:0", "M13:12:12"), jdbc.queryForList("""
            select s.seat_code || ':' || p.position_x::int || ':' || p.position_y::int
            from movie_app.seats s
            join movie_app.seat_layout_positions p on p.id=s.seat_layout_position_id
            where s.hall_id=? order by p.row_label, p.column_number
            """, String.class, UUID.fromString(room.get("id").asText())));
    }

    @Test void venueAuthorizationMissingParentsAndDuplicateNamesDoNotWrite() throws Exception {
        for(String role:List.of("CUSTOMER","CINEMA_STAFF")) {
            mvc.perform(get("/api/v1/admin/venues").with(user("actor").roles(role))).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/admin/locations").with(user("actor").roles(role)).with(csrf()).contentType("application/json").content("{\"name\":\"Denied\",\"code\":\"denied\"}")).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/admin/locations").with(user("admin").roles("ADMIN")).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        create("cinemas","""
            {"locationId":"%s","name":"Missing","address":"Test","opensBeforeMinutes":1,"closesAfterMinutes":1}
            """.formatted(UUID.randomUUID()),404);
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.cinemas",Integer.class));
        create("locations","{\"name\":\"Unique\",\"code\":\"unique\"}",201);
        create("locations","{\"name\":\"Duplicate\",\"code\":\"unique\"}",409);
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.locations",Integer.class));
        create("halls","{\"cinemaId\":\""+UUID.randomUUID()+"\",\"layoutId\":\""+UUID.randomUUID()+"\",\"name\":\"Missing\"}",404);
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.halls",Integer.class));
    }
    @ParameterizedTest @ValueSource(strings={"null","-1","0.5","2147483648"})
    void invalidCinemaOffsetsNeverCreateOrPartiallyUpdate(String invalid) throws Exception {
        UUID cinema=jdbc.queryForObject("select id from movie_app.cinemas",UUID.class);
        UUID location=jdbc.queryForObject("select location_id from movie_app.cinemas where id=?",UUID.class,cinema);
        var before=jdbc.queryForMap("select * from movie_app.cinemas where id=?",cinema);
        for(boolean opening:List.of(true,false)) {
            String input="""
                {"locationId":"%s","name":"Must rollback","address":"Must rollback","opensBeforeMinutes":%s,"closesAfterMinutes":%s}
                """.formatted(location,opening?invalid:"30",opening?"15":invalid);
            create("cinemas",input,400);
            mvc.perform(put("/api/v1/admin/cinemas/"+cinema).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input)).andExpect(status().isBadRequest());
            assertEquals(before,jdbc.queryForMap("select * from movie_app.cinemas where id=?",cinema));
        }
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.cinemas",Integer.class));
    }
    @Test void offsetsAreRequiredPerCinemaAllowZeroAndRemainEditableAfterLayoutLock() throws Exception {
        UUID original=jdbc.queryForObject("select id from movie_app.cinemas",UUID.class);
        UUID location=jdbc.queryForObject("select location_id from movie_app.cinemas where id=?",UUID.class,original);
        create("cinemas","{\"locationId\":\""+location+"\",\"name\":\"Missing\",\"address\":\"Test\"}",400);
        String input="""
            {"locationId":"%s","name":"Zero window","address":"Synthetic","opensBeforeMinutes":0,"closesAfterMinutes":0}
            """.formatted(location);
        UUID cinema=UUID.fromString(body(create("cinemas",input,201)).get("id").asText());
        UUID template=jdbc.queryForObject("select seat_layout_id from movie_app.halls where id=?",UUID.class,hall);
        UUID otherHall=UUID.fromString(body(create("halls","{\"cinemaId\":\""+cinema+"\",\"layoutId\":\""+template+"\",\"name\":\"Zero Hall\"}",201)).get("id").asText());
        jdbc.update("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status) values (?,?,now()+interval '1 day',100,'DRAFT')",movie,otherHall);
        mvc.perform(put("/api/v1/admin/cinemas/"+cinema).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
            .content(input.replace("\"closesAfterMinutes\":0","\"closesAfterMinutes\":2147483647"))).andExpect(status().isOk());
        var reader=new com.se113.movie_ticket_ms.modules.venue.application.TicketVenues(new com.se113.movie_ticket_ms.modules.venue.infrastructure.TicketVenueRepository(jdbc));
        assertEquals(0,reader.forHall(otherHall).opensBeforeMinutes());assertEquals(2147483647,reader.forHall(otherHall).closesAfterMinutes());
        assertEquals(60,reader.forHall(hall).opensBeforeMinutes());assertEquals(60,reader.forHall(hall).closesAfterMinutes());
        assertThrows(Exception.class,()->reader.forHall(UUID.randomUUID()));
        assertThrows(Exception.class,()->jdbc.update("update movie_app.cinemas set check_in_opens_before_minutes=null where id=?",cinema));
        assertThrows(Exception.class,()->jdbc.update("update movie_app.cinemas set check_in_closes_after_minutes=-1 where id=?",cinema));
    }
    @Test void layoutApiRejectsAfterDeletingLastDraftAndSameLayoutReplayPreservesSeatIds() throws Exception {
        UUID cinema=jdbc.queryForObject("select cinema_id from movie_app.halls where id=?",UUID.class,hall);
        UUID template=layout("Lifetime template",2),replacement=layout("Replacement template",3);
        UUID room=UUID.fromString(body(create("halls","{\"cinemaId\":\""+cinema+"\",\"layoutId\":\""+template+"\",\"name\":\"Lifetime Hall\"}",201)).get("id").asText());
        var seats=jdbc.queryForList("select id from movie_app.seats where hall_id=? order by id",room);
        UUID draft=jdbc.queryForObject("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status) values (?,?,now()+interval '1 day',100,'DRAFT') returning id",UUID.class,movie,room);
        jdbc.update("update movie_app.showtimes set status='REMOVED' where id=?",draft);
        jdbc.update("delete from movie_app.showtimes where id=?",draft);
        mvc.perform(put("/api/v1/admin/halls/"+room+"/layout").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
            .content("{\"cinemaId\":\""+cinema+"\",\"layoutId\":\""+replacement+"\"}")).andExpect(status().isConflict());
        mvc.perform(put("/api/v1/admin/halls/"+room+"/layout").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
            .content("{\"cinemaId\":\""+cinema+"\",\"layoutId\":\""+template+"\"}")).andExpect(status().isOk());
        assertEquals(seats,jdbc.queryForList("select id from movie_app.seats where hall_id=? order by id",room));
    }
}

