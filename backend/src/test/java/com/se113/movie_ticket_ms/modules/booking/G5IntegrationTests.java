package com.se113.movie_ticket_ms.modules.booking;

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
@EnabledIfEnvironmentVariable(named="G5_TEST_DB_URL",matches="jdbc:postgresql://127\\.0\\.0\\.1:15433/g5_tests")
class G5IntegrationTests {
    @DynamicPropertySource static void database(DynamicPropertyRegistry r){
        r.add("booking.expiration.enabled",()->"false");
        r.add("spring.datasource.url",()->System.getenv("G5_TEST_DB_URL"));r.add("spring.datasource.username",()->"g1_tests");r.add("spring.datasource.password",()->"g1_tests_local_only");
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    final JsonMapper json=JsonMapper.builder().build();
    UUID movie,location,cinema,hall,otherHall,admin;
    @BeforeAll static void schema(@Autowired JdbcTemplate jdbc)throws Exception{
        assertEquals("g5_tests",jdbc.queryForObject("select current_database()",String.class));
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
    @Autowired com.se113.movie_ticket_ms.modules.scheduling.application.Showtimes showtimes;
    @Autowired com.se113.movie_ticket_ms.modules.booking.application.SeatHolds holds;
    @Autowired com.se113.movie_ticket_ms.modules.booking.application.HoldExpiration expiration;
    @Autowired com.se113.movie_ticket_ms.modules.booking.infrastructure.SeatHoldRepository holdRepository;
    void ageFixture(UUID id){
        // Build historical expired test data without sleeping. Production never rewrites deadlines.
        new org.springframework.transaction.support.TransactionTemplate(transactions).execute(s->{
            jdbc.execute("alter table movie_app.bookings disable trigger guard_booking_changes");
            jdbc.update("update movie_app.bookings set hold_started_at=hold_started_at-interval '1 day',hold_expires_at=hold_expires_at-interval '1 day' where id=?",id);
            jdbc.update("update movie_app.showtime_seats set hold_expires_at=hold_expires_at-interval '1 day' where booking_id=?",id);
            jdbc.execute("set constraints all immediate");
            jdbc.execute("set constraints all deferred");
            jdbc.execute("alter table movie_app.bookings enable trigger guard_booking_changes");return null;
        });
    }
    UUID attempt(UUID booking,String status){
        return jdbc.queryForObject("insert into movie_app.payment_attempts(booking_id,provider,provider_environment,payment_method,amount,currency,provider_amount,provider_currency,exchange_rate,status,is_active) select id,'FAKE','TEST','FAKE',total_amount,currency,total_amount,currency,1,?,? from movie_app.bookings where id=? returning id",UUID.class,status,List.of("CREATED","PENDING","UNKNOWN").contains(status),booking);
    }
    @Test void timeoutAndEndAreAtomicOwnedAndRepeatable(){
        UUID id=screening(),actor=customer("expiry"),other=customer("end-intruder");
        var hold=holds.confirm(actor,UUID.randomUUID(),new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,seats(id)));
        assertFalse(expiration.expire(hold.id()));
        assertThrows(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Missing.class,()->expiration.end(other,hold.id()));
        ageFixture(hold.id());assertTrue(holdRepository.expiredCandidates(null).contains(hold.id()));
        assertTrue(expiration.expire(hold.id()));assertFalse(expiration.expire(hold.id()));
        assertEquals("EXPIRED",expiration.end(actor,hold.id()).hold().status());
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where state='AVAILABLE' and booking_id is null",Integer.class));
        var next=holds.confirm(actor,UUID.randomUUID(),new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,seats(id)));
        assertEquals("CANCELLED",expiration.end(actor,next.id()).hold().status());
        assertEquals("CANCELLED",expiration.end(actor,next.id()).hold().status());
        var unattended=holds.confirm(actor,UUID.randomUUID(),new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,seats(id)));
        ageFixture(unattended.id());
        var worker=new com.se113.movie_ticket_ms.modules.booking.infrastructure.HoldExpirationWorker(holdRepository,expiration);
        worker.sweep();worker.sweep();
        new com.se113.movie_ticket_ms.modules.booking.infrastructure.HoldExpirationWorker(holdRepository,expiration).sweep();
        assertEquals("EXPIRED",holds.read(actor,unattended.id()).hold().status());
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"CREATED","PENDING","UNKNOWN","FAILED"})
    void uncertainPaymentPreventsReleaseAndFailedRetainsOriginalHold(String state){
            UUID id=screening(),actor=customer("payment-"+state.toLowerCase(java.util.Locale.ROOT));
            UUID key=UUID.randomUUID();var command=new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,seats(id));
            var hold=holds.confirm(actor,key,command);
            attempt(hold.id(),state);
            assertEquals(hold,holds.confirm(actor,key,command));
            assertEquals(hold,holds.read(actor,hold.id()).hold());assertFalse(expiration.expire(hold.id()));
            ageFixture(hold.id());
            if(state.equals("FAILED"))assertTrue(expiration.expire(hold.id()));
            else {assertFalse(expiration.expire(hold.id()));assertThrows(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Conflict.class,()->expiration.end(actor,hold.id()));}
    }
    UUID screening(){return showtimes.create(new com.se113.movie_ticket_ms.modules.scheduling.application.Showtimes.Input(movie,location,cinema,hall,java.time.OffsetDateTime.parse("2035-03-01T19:00:00+07:00"),new java.math.BigDecimal("100000"),"PUBLISHED",null)).id();}
    UUID customer(String suffix){return jdbc.queryForObject("insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at) values (?,'synthetic-hash','Customer','CUSTOMER','ACTIVE',now()) returning id",UUID.class,"g5-"+suffix+"@example.test");}
    org.springframework.test.web.servlet.request.RequestPostProcessor principal(UUID id){
        var version=jdbc.queryForObject("select updated_at from movie_app.users where id=?",java.sql.Timestamp.class,id).toInstant();
        return authentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            new com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity.SessionUser(id,version),null,
            List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"))));
    }
    JsonNode body(MvcResult result)throws Exception{return json.readTree(result.getResponse().getContentAsString());}
    @Test void httpOwnershipCsrfReplay()throws Exception{
        UUID id=screening(),actor=customer("http"),other=customer("http-other"),key=UUID.randomUUID();var ids=seats(id);
        mvc.perform(get("/api/v1/showtimes/"+UUID.randomUUID()+"/seats").with(principal(actor))).andExpect(status().isNotFound());
        String body="{\"showtimeId\":\""+id+"\",\"seatIds\":[\""+ids.getFirst()+"\"]}";
        mvc.perform(post("/api/v1/bookings/holds").with(principal(actor)).header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isForbidden());
        var first=body(mvc.perform(post("/api/v1/bookings/holds").with(principal(actor)).with(csrf()).header("Idempotency-Key",key).contentType("application/json").content(body))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andReturn());
        String booking=first.get("hold").get("id").asText();
        mvc.perform(get("/api/v1/bookings/"+booking).with(principal(actor)))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.summary.movieId").value(movie.toString()))
            .andExpect(jsonPath("$.summary.movieTitle").value("G4 film"))
            .andExpect(jsonPath("$.summary.cinema").value("G4 Cinema"))
            .andExpect(jsonPath("$.summary.hall").value("Hall A"))
            .andExpect(jsonPath("$.summary.startsAt").value("2035-03-01T12:00:00Z"))
            .andExpect(jsonPath("$.summary.seatLabels[0]").value(jdbc.queryForObject(
                "select seat_code from movie_app.seats where id=?",String.class,ids.getFirst())));
        mvc.perform(get("/api/v1/bookings/"+booking).with(principal(other))).andExpect(status().isNotFound());
        UUID bookingId = UUID.fromString(booking);
        long beforeAccess = jdbc.queryForObject(
            "select source_version from movie_app.transaction_retention where booking_id=?", Long.class, bookingId);
        mvc.perform(post("/api/v1/bookings/"+booking+"/detail").with(principal(other)).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/bookings/"+booking+"/detail").with(principal(actor))).andExpect(status().isForbidden());
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.transaction_access_audit where booking_id=?", Integer.class, bookingId));
        mvc.perform(post("/api/v1/bookings/"+booking+"/detail").with(principal(actor)).with(csrf())).andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject("""
            select count(*) from movie_app.transaction_access_audit where booking_id=? and actor_id=? and purpose='DETAIL'
            """, Integer.class, bookingId, actor));
        assertEquals(beforeAccess + 1, jdbc.queryForObject(
            "select source_version from movie_app.transaction_retention where booking_id=?", Long.class, bookingId));
        assertEquals(first.path("hold"), body(mvc.perform(get("/api/v1/bookings/"+booking).with(principal(actor)))
            .andExpect(status().isOk()).andReturn()).path("hold"));
        mvc.perform(post("/api/v1/bookings/"+booking+"/end").with(principal(other)).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/bookings/holds").with(principal(other)).with(csrf()).header("Idempotency-Key",key).contentType("application/json").content(body)).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/bookings/"+booking+"/end").with(principal(actor)).with(csrf())).andExpect(status().isOk());
        showtimes.edit(id,new com.se113.movie_ticket_ms.modules.scheduling.application.Showtimes.Input(movie,location,cinema,hall,
            java.time.OffsetDateTime.parse("2035-03-01T20:00:00+07:00"),new java.math.BigDecimal("150000"),"PUBLISHED",java.math.BigDecimal.ONE));
        mvc.perform(get("/api/v1/bookings/"+booking).with(principal(actor)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.summary.startsAt").value("2035-03-01T12:00:00Z"))
            .andExpect(jsonPath("$.hold.total").value("100000.00"));
        mvc.perform(post("/api/v1/bookings/holds").with(principal(actor)).with(csrf()).header("Idempotency-Key",key).contentType("application/json").content(body))
            .andExpect(status().isOk()).andExpect(jsonPath("$.hold.id").value(booking)).andExpect(jsonPath("$.hold.status").value("CANCELLED"));
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.bookings",Integer.class));
        jdbc.update("update movie_app.users set status='SUSPENSE' where id=?",actor);
        mvc.perform(get("/api/v1/bookings/"+booking).with(principal(actor))).andExpect(status().isUnauthorized());
    }
    List<UUID> seats(UUID id){return jdbc.query("select seat_id from movie_app.showtime_seats where showtime_id=? order by seat_id",(r,n)->r.getObject(1,UUID.class),id);}
    @Test void atomicRejectsInvalidSelectionAndReplaysOriginal(){
        UUID id=screening(),actor=customer("atomic"),other=customer("other"),key=UUID.randomUUID();var ids=seats(id);
        var command=new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,List.of(ids.getFirst()));
        var first=holds.confirm(actor,key,command);
        assertEquals(first,holds.confirm(actor,key,command));
        assertThrows(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Conflict.class,()->holds.confirm(actor,key,new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,ids)));
        assertThrows(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Conflict.class,()->holds.confirm(other,UUID.randomUUID(),new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,ids)));
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.bookings",Integer.class));
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where state='AVAILABLE'",Integer.class));
        for(var invalid:List.of(List.of(ids.getFirst(),ids.getFirst()),List.of(UUID.randomUUID()))){
            assertThrows(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Invalid.class,()->holds.confirm(other,UUID.randomUUID(),new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,invalid)));
        }
        jdbc.queryForObject("select movie_app.change_system_settings(?,(select version_id from movie_app.current_system_settings),1,10,15,180)",Long.class,admin);
        assertThrows(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Invalid.class,()->holds.confirm(other,UUID.randomUUID(),new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,ids)));
        var own=holds.map(actor,id);assertEquals(1,own.holds().size());assertEquals(1,own.seats().stream().filter(s->s.state().equals("SELECTED")).count());
        var theirs=holds.map(other,id);assertTrue(theirs.holds().isEmpty());assertEquals(1,theirs.seats().stream().filter(s->s.state().equals("HELD")).count());
    }
    @Test void competingMultiSeatTransactionsHaveOneWinner()throws Exception{
        UUID id=screening(),a=customer("race-a"),b=customer("race-b");var selected=seats(id);
        var barrier=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var jobs=new ArrayList<java.util.concurrent.Future<Boolean>>();
            for(UUID actor:List.of(a,b))jobs.add(pool.submit(()->{barrier.await(10,java.util.concurrent.TimeUnit.SECONDS);try{
                holds.confirm(actor,UUID.randomUUID(),new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,selected));return true;
            }catch(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Conflict ex){return false;}}));
            int won=0;for(var job:jobs)if(job.get(20,java.util.concurrent.TimeUnit.SECONDS))won++;
            assertEquals(1,won);
        }
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.bookings",Integer.class));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where state='HELD'",Integer.class));
    }
    @Test void concurrentIdenticalRequestsReturnOneBooking()throws Exception{
        UUID id=screening(),actor=customer("replay-race"),key=UUID.randomUUID();
        var command=new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,seats(id));
        var barrier=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            java.util.concurrent.Callable<UUID> job=()->{barrier.await(10,java.util.concurrent.TimeUnit.SECONDS);return holds.confirm(actor,key,command).id();};
            var a=pool.submit(job);var b=pool.submit(job);assertEquals(a.get(20,java.util.concurrent.TimeUnit.SECONDS),b.get(20,java.util.concurrent.TimeUnit.SECONDS));
        }
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.bookings",Integer.class));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where state='HELD'",Integer.class));
    }
    @Test void snapshotAndDeadlineSurvivePolicyChangeAndRead(){
        UUID id=screening(),actor=customer("snapshot"),key=UUID.randomUUID();
        var command=new com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Selection(id,seats(id));
        var hold=holds.confirm(actor,key,command);
        assertEquals("200000.00",hold.total());assertEquals(10,hold.holdMinutes());assertEquals(180,hold.refundMinutes());
        jdbc.queryForObject("select movie_app.change_system_settings(?,(select version_id from movie_app.current_system_settings),1,5,7,90)",Long.class,admin);
        assertEquals(hold,holds.read(actor,hold.id()).hold());assertEquals(hold,holds.confirm(actor,key,command));
        assertThrows(com.se113.movie_ticket_ms.modules.booking.application.SeatHolds.Missing.class,()->holds.read(customer("intruder"),hold.id()));
        var started=jdbc.queryForObject("select hold_started_at from movie_app.bookings where id=?",java.sql.Timestamp.class,hold.id()).toInstant();
        assertEquals(started.plusSeconds(600),hold.deadline());assertTrue(holds.read(actor,hold.id()).serverTime().isBefore(hold.deadline()));
    }
    @Test void realMapUsesPhysicalIdsAndHidesBuyerData() throws Exception {
        UUID id=screening(); var result=holds.map(UUID.randomUUID(),id);
        assertEquals(2,result.seats().size()); assertEquals(10,result.maxSeats());
        assertEquals(Set.of("A1","A2"),result.seats().stream().map(s->s.code()).collect(java.util.stream.Collectors.toSet()));
        assertTrue(result.seats().stream().allMatch(s->s.state().equals("AVAILABLE")));
        mvc.perform(get("/api/v1/showtimes/"+id+"/seats")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/showtimes/"+id+"/seats").with(user("staff").roles("CINEMA_STAFF"))).andExpect(status().isForbidden());
    }
}
