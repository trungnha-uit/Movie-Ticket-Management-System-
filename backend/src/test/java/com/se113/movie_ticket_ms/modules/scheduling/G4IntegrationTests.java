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
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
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
    @Test void publicQueryUsesVietnamBoundariesHierarchyPaginationAndPublication()throws Exception{
        var first=create(hall,"2036-08-01T00:00:00+07:00","PUBLISHED");
        create(otherHall,"2036-07-31T23:59:00+07:00","PUBLISHED");
        var last=create(hall,"2036-08-01T23:59:00+07:00","PUBLISHED");
        create(otherHall,"2036-08-02T00:00:00+07:00","PUBLISHED");
        create(hall,"2036-08-01T12:00:00+07:00","DRAFT");
        var removed=create(hall,"2036-08-01T15:00:00+07:00","PUBLISHED");
        jdbc.update("update movie_app.showtimes set status='REMOVED' where id=?::uuid",removed.get("id").asText());
        var past=create(hall,"2001-08-01T12:00:00+07:00","PUBLISHED");
        var query=get("/api/v1/showtimes").param("movieId",movie.toString()).param("locationId",location.toString()).param("cinemaId",cinema.toString()).param("on","2036-08-01").param("size","1");
        mvc.perform(query).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
            .andExpect(jsonPath("$.total").value(2)).andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(first.get("id").asText())).andExpect(jsonPath("$.items[0].startsAt").value("2036-07-31T17:00:00Z"));
        mvc.perform(get("/api/v1/showtimes").param("movieId",movie.toString()).param("on","2036-08-01").param("page","1").param("size","1"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(last.get("id").asText()));
        for(String filter:List.of("locationId","cinemaId"))mvc.perform(get("/api/v1/showtimes").param("movieId",movie.toString()).param("on","2036-08-01").param(filter,UUID.randomUUID().toString()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mvc.perform(get("/api/v1/showtimes/"+removed.get("id").asText())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/showtimes/"+past.get("id").asText())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/showtimes").param("movieId",movie.toString()).param("on","2001-08-01")).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    }
    @Test void publicAvailabilityDistinguishesBookedHeldMixedAndUnallocatedWithoutWrites()throws Exception{
        var available=create(hall,"2036-09-01T12:00:00+07:00","PUBLISHED");
        var mixed=create(hall,"2036-09-02T12:00:00+07:00","PUBLISHED");hold(mixed.get("id").asText(),1);
        var held=create(hall,"2036-09-03T12:00:00+07:00","PUBLISHED");hold(held.get("id").asText(),2);
        var draft=create(otherHall,"2036-09-01T12:00:00+07:00","DRAFT");
        UUID buyer=customer();jdbc.execute(Files.readString(Path.of("src/test/resources/g2-purchase.sql")).formatted(buyer));
        UUID sold=jdbc.queryForObject("select showtime_id from movie_app.bookings where customer_id=?",UUID.class,buyer);
        var before=jdbc.queryForList("select to_jsonb(s)::text from movie_app.showtime_seats s order by showtime_id,seat_id",String.class);
        String[] ids={available.get("id").asText(),mixed.get("id").asText(),held.get("id").asText(),sold.toString()};
        String[] states={"AVAILABLE","AVAILABLE","TEMPORARILY_UNAVAILABLE","SOLD_OUT"};
        for(int n=0;n<ids.length;n++){
            var detail=body(mvc.perform(get("/api/v1/showtimes/"+ids[n])).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andReturn());
            assertEquals(states[n],detail.get("screening").get("availability").get("status").asText());
            assertFalse(detail.toString().contains("customerId"));assertFalse(detail.toString().contains("bookingId"));assertFalse(detail.toString().contains("settingsVersion"));
        }
        mvc.perform(get("/api/v1/showtimes/"+draft.get("id").asText())).andExpect(status().isNotFound());
        var soldRow=jdbc.queryForMap("select movie_id,starts_at from movie_app.showtimes where id=?",sold);
        String day=((java.sql.Timestamp)soldRow.get("starts_at")).toInstant().atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate().toString();
        mvc.perform(get("/api/v1/showtimes").param("movieId",soldRow.get("movie_id").toString()).param("on",day)).andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].availability.status").value("SOLD_OUT"));
        assertEquals(before,jdbc.queryForList("select to_jsonb(s)::text from movie_app.showtime_seats s order by showtime_id,seat_id",String.class));
    }
    @Test void malformedPublicQueriesFailAndArchivedMoviesStayPrivate()throws Exception{
        for(String suffix:List.of("","?movieId=bad","?movieId="+movie+"&on=2026-02-30","?movieId="+movie+"&size=101","?movieId="+movie+"&page=-1","?movieId="+movie+"&on=+10000-01-01"))
            mvc.perform(get("/api/v1/showtimes"+suffix)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.requestId").exists());
        mvc.perform(get("/api/v1/showtimes/"+UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/showtimes/invalid")).andExpect(status().isBadRequest());
        jdbc.update("update movie_app.movies set status='ARCHIVED' where id=?",movie);
        mvc.perform(get("/api/v1/showtimes").param("movieId",movie.toString())).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/showtimes").with(csrf())).andExpect(status().isUnauthorized());
    }
    UUID customer(){return jdbc.queryForObject("insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at) values (?,'synthetic-hash','Customer','CUSTOMER','ACTIVE',now()) returning id",UUID.class,UUID.randomUUID()+"@example.test");}
    Map<String,Object> hold(String screening,int seats){
        UUID buyer=customer();var tx=new org.springframework.transaction.support.TransactionTemplate(transactions);
        return tx.execute(s->{
            var price=jdbc.queryForObject("select base_price from movie_app.showtimes where id=?::uuid",java.math.BigDecimal.class,screening);
            var book=jdbc.queryForMap("insert into movie_app.bookings(customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount) values (?,?::uuid,?,now(),now()+interval '10 minutes',?) returning *",buyer,screening,seats,price.multiply(java.math.BigDecimal.valueOf(seats)));
            var selection=jdbc.queryForList("select seat_id from movie_app.showtime_seats where showtime_id=?::uuid and state='AVAILABLE' order by seat_id limit ?",UUID.class,screening,seats);
            assertEquals(seats,selection.size());
            for(UUID seat:selection){
                jdbc.update("insert into movie_app.booking_seats(booking_id,showtime_id,seat_id,unit_price) values (?,?::uuid,?,?)",book.get("id"),screening,seat,price);
                jdbc.update("update movie_app.showtime_seats set state='HELD',booking_id=?,hold_expires_at=? where showtime_id=?::uuid and seat_id=?",book.get("id"),book.get("hold_expires_at"),screening,seat);
            }
            return book;
        });
    }
    UUID attempt(Map<String,Object> booking,String status){
        return jdbc.queryForObject("""
            insert into movie_app.payment_attempts(booking_id,provider,provider_environment,payment_method,amount,currency,provider_amount,provider_currency,exchange_rate,status,is_active)
            values (?,'FAKE','TEST','FAKE',?,'VND',?,'VND',1,?,?) returning id
            """,UUID.class,booking.get("id"),booking.get("total_amount"),booking.get("total_amount"),status,List.of("CREATED","PENDING","UNKNOWN").contains(status));
    }
    @Test void activeHoldAndConfirmedPurchaseRejectEveryMutationPath()throws Exception{
        var row=create(hall,"2035-06-01T19:00:00+07:00","PUBLISHED");String id=row.get("id").asText();hold(id,1);
        mvc.perform(put("/api/v1/admin/showtimes/"+id).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-06-01T19:00:00+07:00","125000","PUBLISHED",1))).andExpect(status().isConflict());
        mvc.perform(put("/api/v1/admin/showtimes/"+id).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-06-01T19:00:00+07:00","100000","REMOVED",1))).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/admin/showtimes/"+id+"/remove").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"expectedVersion\":1}")).andExpect(status().isConflict());
        UUID buyer=customer();jdbc.execute(Files.readString(Path.of("src/test/resources/g2-purchase.sql")).formatted(buyer));
        UUID confirmed=jdbc.queryForObject("select showtime_id from movie_app.bookings where customer_id=?",UUID.class,buyer);
        String ticket=jdbc.queryForObject("select to_jsonb(t)::text from movie_app.tickets t join movie_app.bookings b on b.id=t.booking_id where b.customer_id=?",String.class,buyer);
        mvc.perform(post("/api/v1/admin/showtimes/"+confirmed+"/remove").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"expectedVersion\":1}")).andExpect(status().isConflict());
        for(String mutation:List.of("base_price=base_price+1","status='DRAFT'","status='REMOVED'"))assertThrows(Exception.class,()->jdbc.update("update movie_app.showtimes set "+mutation+" where id=?",confirmed));
        assertThrows(Exception.class,()->jdbc.update("delete from movie_app.showtimes where id=?",confirmed));
        assertEquals(ticket,jdbc.queryForObject("select to_jsonb(t)::text from movie_app.tickets t join movie_app.bookings b on b.id=t.booking_id where b.customer_id=?",String.class,buyer));
    }
    @Test void expiredHoldsPendingAttemptsAndStaleTransactionClocksAreDistinguished()throws Exception{
        jdbc.queryForObject("select movie_app.change_system_settings(?,(select version_id from movie_app.current_system_settings),10,1,15,180)",Long.class,admin);
        var rows=new ArrayList<JsonNode>();var books=new ArrayList<Map<String,Object>>();
        for(int day=1;day<=4;day++){var row=create(hall,"2035-07-0"+day+"T19:00:00+07:00","PUBLISHED");rows.add(row);books.add(hold(row.get("id").asText(),1));}
        attempt(books.get(0),"PENDING");UUID failed=attempt(books.get(1),"FAILED");
        var ready=new java.util.concurrent.CountDownLatch(1);var expired=new java.util.concurrent.CountDownLatch(1);
        try(var executor=java.util.concurrent.Executors.newSingleThreadExecutor()){
            var stale=executor.submit(()->{
                var transaction=new org.springframework.transaction.support.TransactionTemplate(transactions);transaction.setTimeout(90);
                return transaction.execute(s->{
                    var beginning=jdbc.queryForObject("select now()",java.sql.Timestamp.class);assertTrue(beginning.before((java.sql.Timestamp)books.get(3).get("hold_expires_at")));ready.countDown();
                    try{assertTrue(expired.await(75,java.util.concurrent.TimeUnit.SECONDS));}catch(InterruptedException ex){Thread.currentThread().interrupt();throw new AssertionError(ex);}
                    var failure=assertThrows(org.springframework.dao.DataAccessException.class,()->attempt(books.get(3),"PENDING"));
                    s.setRollbackOnly();return failure.getMostSpecificCause().getMessage().contains("original live hold");
                });
            });
            assertTrue(ready.await(5,java.util.concurrent.TimeUnit.SECONDS));
            // Synchronize exactly to the captured one-minute server deadline.
            var deadline=books.stream().map(b->(java.sql.Timestamp)b.get("hold_expires_at")).max(Comparator.naturalOrder()).orElseThrow();
            try{jdbc.queryForList("select pg_sleep_until(?::timestamptz)",deadline.toInstant().toString());}finally{expired.countDown();}
            assertTrue(stale.get(10,java.util.concurrent.TimeUnit.SECONDS));
        }
        String pendingId=rows.get(0).get("id").asText();
        mvc.perform(post("/api/v1/admin/showtimes/"+pendingId+"/remove").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"expectedVersion\":1}")).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("PENDING")));
        assertThrows(Exception.class,()->jdbc.update("update movie_app.showtimes set status='REMOVED' where id=?::uuid",pendingId));
        String ended=rows.get(1).get("id").asText();
        UUID replacement=jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values ('replacement','Replacement film','Synthetic',120,'P','https://example.test/p.png') returning id",UUID.class);
        mvc.perform(put("/api/v1/admin/showtimes/"+ended).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content(input(hall,"2035-07-02T19:00:00+07:00","125000","PUBLISHED",1).replace(movie.toString(),replacement.toString()))).andExpect(status().isOk());
        var history=body(mvc.perform(get("/api/v1/admin/bookings?size=100").with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andReturn());
        boolean originalFound=false;for(var purchase:history.get("items"))if(purchase.get("id").asText().equals(books.get(1).get("id").toString())){assertEquals("G4 film",purchase.get("movie").asText());originalFound=true;}
        assertTrue(originalFound);
        assertThrows(Exception.class,()->attempt(books.get(1),"PENDING"));
        assertThrows(Exception.class,()->jdbc.update("update movie_app.payment_attempts set status='PENDING',is_active=false where id=?",failed));
        var confirmation=assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("update movie_app.bookings set status='CONFIRMED',confirmed_at=clock_timestamp() where id=?",books.get(1).get("id")));
        assertTrue(confirmation.getMostSpecificCause().getMessage().contains("changed or removed captured screening"));
        assertEquals(1,jdbc.queryForObject("select version from movie_app.booking_screening_revisions where booking_id=?",Integer.class,books.get(1).get("id")));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_revisions where showtime_id=?::uuid",Integer.class,ended));
        assertEquals(movie,jdbc.queryForObject("select movie_id from movie_app.showtime_revisions where showtime_id=?::uuid and version=1",UUID.class,ended));
        mvc.perform(post("/api/v1/admin/showtimes/"+rows.get(2).get("id").asText()+"/remove").with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json").content("{\"expectedVersion\":1}")).andExpect(status().isOk());
    }
}
