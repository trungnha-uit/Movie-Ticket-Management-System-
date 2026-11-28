package com.se113.movie_ticket_ms.modules.scheduling;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named="G4_TEST_DB_URL",matches="jdbc:postgresql://127\\.0\\.0\\.1:15433/g4_tests")
class G4IntegrationTests {
    @DynamicPropertySource static void database(DynamicPropertyRegistry r){
        r.add("spring.datasource.url",()->System.getenv("G4_TEST_DB_URL"));r.add("spring.datasource.username",()->"g1_tests");r.add("spring.datasource.password",()->"g1_tests_local_only");
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    final JsonMapper json=JsonMapper.builder().build();
    UUID movie,location,cinema,hall,otherHall,admin;
    @BeforeAll static void schema(@Autowired JdbcTemplate jdbc)throws Exception{
        assertEquals("g4_tests",jdbc.queryForObject("select current_database()",String.class));
        if(Boolean.FALSE.equals(jdbc.queryForObject("select exists(select 1 from pg_namespace where nspname='movie_app')",Boolean.class))){
            try(var paths=Files.list(Path.of("src/main/resources/db/migration"))){for(var p:paths.filter(p->p.toString().endsWith(".sql")).sorted(Comparator.comparingInt(p->Integer.parseInt(p.getFileName().toString().split("__")[0].substring(1)))).toList())jdbc.execute(Files.readString(p));}
        }
    }
    @BeforeEach void fixture(){
        jdbc.execute("truncate movie_app.users,movie_app.movies,movie_app.locations,movie_app.seat_layouts cascade");
        jdbc.execute("""
            with v as (insert into movie_app.system_setting_versions(max_seats,m_seat_holds,m_movie_gap,m_refund,source)
            values(10,10,15,180,'INITIAL_OWNER_POLICY') returning id) insert into movie_app.current_system_settings select true,id from v
            """);
        admin=jdbc.queryForObject("insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at) values ('g4-admin@example.test','synthetic-hash','Admin','ADMIN','ACTIVE',now()) returning id",UUID.class);
        location=jdbc.queryForObject("insert into movie_app.locations(name,code) values ('G4 district','g4') returning id",UUID.class);
        cinema=jdbc.queryForObject("insert into movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes) values (?,'G4 Cinema','Synthetic',60,60) returning id",UUID.class,location);
        UUID layout=jdbc.queryForObject("insert into movie_app.seat_layouts(name) values ('G4 template') returning id",UUID.class);
        for(int n=1;n<=2;n++)jdbc.update("insert into movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y) values (?,?,'A',?,?,0)",layout,"A"+n,n,n);
        hall=room(layout,"Hall A");otherHall=room(layout,"Hall B");
        movie=jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values ('g4-film','G4 film','Synthetic',120,'P','https://example.test/p.png') returning id",UUID.class);
    }
    UUID room(UUID layout,String name){
        UUID id=jdbc.queryForObject("insert into movie_app.halls(cinema_id,seat_layout_id,name) values (?,?,?) returning id",UUID.class,cinema,layout,name);
        jdbc.update("insert into movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code) select ?,seat_layout_id,id,seat_code from movie_app.seat_layout_positions where seat_layout_id=?",id,layout);return id;
    }
    String input(UUID room,String start,String price,String state,long version){return """
        {"movieId":"%s","locationId":"%s","cinemaId":"%s","hallId":"%s","startsAt":"%s","basePrice":%s,"status":"%s","expectedVersion":%s}
        """.formatted(movie,location,cinema,room,start,price,state,version);}
    JsonNode body(MvcResult result)throws Exception{return json.readTree(result.getResponse().getContentAsString());}
    JsonNode create(UUID room,String start,String state)throws Exception{return body(mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(room,start,"100000",state,1))).andExpect(status().isCreated()).andReturn());}
    @Test void createEditMoveRemovePreservesCapturedPolicyAndPhysicalHistory()throws Exception{
        var first=create(hall,"2035-03-01T19:00:00+07:00","DRAFT");String id=first.get("id").asText();
        assertEquals("2035-03-01T12:00:00Z",first.get("startsAt").asText());assertEquals(15,first.get("capturedBufferMinutes").asInt());
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where showtime_id=?::uuid",Integer.class,id));
        jdbc.queryForObject("select movie_app.change_system_settings(?,(select version_id from movie_app.current_system_settings),10,10,7,180)",Long.class,admin);
        var changed=body(mvc.perform(put("/api/v1/admin/showtimes/"+id).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(otherHall,"2035-03-01T20:00:00+07:00","120000","PUBLISHED",1))).andExpect(status().isOk()).andReturn());
        assertEquals(15,changed.get("capturedBufferMinutes").asInt());assertEquals(first.get("settingsVersion"),changed.get("settingsVersion"));assertEquals(2,changed.get("version").asInt());
        assertEquals(otherHall.toString(),changed.get("hallId").asText());
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where showtime_id=?::uuid and hall_id=?",Integer.class,id,otherHall));
        assertNotNull(jdbc.queryForObject("select layout_locked_at from movie_app.halls where id=?",java.sql.Timestamp.class,hall));
        var second=create(hall,"2035-03-02T19:00:00+07:00","PUBLISHED");assertEquals(7,second.get("capturedBufferMinutes").asInt());
        mvc.perform(put("/api/v1/admin/showtimes/"+id).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(otherHall,"2035-03-01T21:00:00+07:00","120000","PUBLISHED",1))).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/admin/showtimes/"+id+"/remove").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"expectedVersion\":2}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REMOVED"));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where showtime_id=?::uuid",Integer.class,id));
        mvc.perform(get("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).param("on","2035-03-01").param("locationId",location.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
    }
    @Test void invalidInputsAndArchivedMovieDoNotWrite()throws Exception{
        for(String price:List.of("0","-1","0.001","1000000000000"))mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-03-01T19:00:00+07:00",price,"DRAFT",1))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-03-01T19:00:00","100","DRAFT",1))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-03-01T19:00:00+07:00","100","DRAFT",1).replace(cinema.toString(),UUID.randomUUID().toString()))).andExpect(status().isBadRequest());
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.showtimes",Integer.class));
        jdbc.update("update movie_app.movies set status='ARCHIVED' where id=?",movie);
        mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-03-01T19:00:00+07:00","100","PUBLISHED",1))).andExpect(status().isConflict());
    }
    @Test void anonymousRolesAndCsrfCannotManageShowtimes()throws Exception{
        mvc.perform(get("/api/v1/admin/showtimes")).andExpect(status().isUnauthorized());
        for(String role:List.of("CUSTOMER","CINEMA_STAFF")){
            mvc.perform(get("/api/v1/admin/showtimes").with(user("actor").roles(role))).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/admin/showtimes").with(user("actor").roles(role)).with(csrf()).contentType("application/json").content(input(hall,"2035-03-01T19:00:00+07:00","100","PUBLISHED",1))).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).contentType("application/json").content(input(hall,"2035-03-01T19:00:00+07:00","100","PUBLISHED",1))).andExpect(status().isForbidden());
    }
    @Test void precedingCapturedBuffersAndApplicationConflictDetailsAreExact()throws Exception{
        var first=create(hall,"2035-05-01T19:00:00+07:00","PUBLISHED");
        jdbc.queryForObject("select movie_app.change_system_settings(?,(select version_id from movie_app.current_system_settings),10,10,7,180)",Long.class,admin);
        mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-05-01T21:14:00+07:00","100","PUBLISHED",1)))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SCHEDULE_CONFLICT")).andExpect(jsonPath("$.conflicts[0].id").value(first.get("id").asText()))
            .andExpect(jsonPath("$.conflicts[0].bufferEndsAt").value("2035-05-01T14:15:00Z"));
        var next=create(hall,"2035-05-01T21:15:00+07:00","PUBLISHED");assertEquals(7,next.get("capturedBufferMinutes").asInt());
        create(otherHall,"2035-05-01T19:00:00+07:00","DRAFT");
        mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(otherHall,"2035-05-01T21:06:00+07:00","100","PUBLISHED",1))).andExpect(status().isConflict());
        create(otherHall,"2035-05-01T21:07:00+07:00","PUBLISHED");
        mvc.perform(put("/api/v1/admin/showtimes/"+first.get("id").asText()).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-05-01T19:01:00+07:00","100","PUBLISHED",1))).andExpect(status().isConflict());
        assertEquals("2035-05-01T12:00:00Z",jdbc.queryForObject("select starts_at from movie_app.showtimes where id=?::uuid",java.sql.Timestamp.class,first.get("id").asText()).toInstant().toString());
    }
    @Test void concurrentDifferentMoviesInOneHallHaveOneWinner()throws Exception{
        UUID other=jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values ('second','Second','Synthetic',120,'P','https://example.test/p.png') returning id",UUID.class);
        var barrier=new java.util.concurrent.CyclicBarrier(2);
        try(var executor=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var jobs=new ArrayList<java.util.concurrent.Future<Integer>>();
            for(UUID film:List.of(movie,other))jobs.add(executor.submit(()->{
                barrier.await(5,java.util.concurrent.TimeUnit.SECONDS);
                return mvc.perform(post("/api/v1/admin/showtimes").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
                    .content(input(hall,"2035-05-01T19:00:00+07:00","100","PUBLISHED",1).replace(movie.toString(),film.toString()))).andReturn().getResponse().getStatus();
            }));
            var statuses=new ArrayList<Integer>();for(var job:jobs)statuses.add(job.get(10,java.util.concurrent.TimeUnit.SECONDS));Collections.sort(statuses);
            assertEquals(List.of(201,409),statuses);
        }
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.showtimes",Integer.class));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats",Integer.class));
    }
    @Test void archivedMovieCannotReactivateRemovedScreening()throws Exception{
        var draft=create(hall,"2035-05-01T19:00:00+07:00","DRAFT");String id=draft.get("id").asText();
        mvc.perform(post("/api/v1/admin/showtimes/"+id+"/remove").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"expectedVersion\":1}")).andExpect(status().isOk());
        jdbc.update("update movie_app.movies set status='ARCHIVED' where id=?",movie);
        for(String state:List.of("DRAFT","PUBLISHED"))mvc.perform(put("/api/v1/admin/showtimes/"+id).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-05-01T19:00:00+07:00","100",state,2))).andExpect(status().isConflict());
        assertThrows(Exception.class,()->jdbc.update("update movie_app.showtimes set status='PUBLISHED' where id=?::uuid",id));
    }
}
