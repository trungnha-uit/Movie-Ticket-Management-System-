package com.se113.movie_ticket_ms.modules.catalog;

import com.se113.movie_ticket_ms.modules.catalog.application.AdminMovies;
import com.se113.movie_ticket_ms.modules.catalog.infrastructure.AdminMovieRepository;
import com.se113.movie_ticket_ms.modules.scheduling.application.MovieSchedules;
import com.se113.movie_ticket_ms.modules.venue.application.VenueManagement;
import com.se113.movie_ticket_ms.modules.venue.infrastructure.VenueManagementRepository;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

/** Native two-session checks. Explicit outer transactions match the application
 * REQUIRED boundaries and use only the fixed disposable loopback g3_tests DB.
 */
@EnabledIfEnvironmentVariable(named="G3_TEST_DB_URL",matches="jdbc:postgresql://127\\.0\\.0\\.1:15433/g3_tests")
class G3PersistenceTests {
    static JdbcTemplate jdbc;
    static TransactionTemplate tx;
    static VenueManagement venues;
    static AdminMovies movies;
    record Fixture(UUID movie,UUID cinema,UUID hall,UUID layout) {}
    @BeforeAll static void setup() throws Exception {
        var source=new DriverManagerDataSource(System.getenv("G3_TEST_DB_URL"),"g1_tests","g1_tests_local_only");
        jdbc=new JdbcTemplate(source);
        tx=new TransactionTemplate(new DataSourceTransactionManager(source));tx.setTimeout(10);
        assertEquals("g3_tests",jdbc.queryForObject("select current_database()",String.class));
        if(Boolean.FALSE.equals(jdbc.queryForObject("select exists(select 1 from pg_namespace where nspname='movie_app')",Boolean.class))) {
            try(var paths=Files.list(Path.of("src/main/resources/db/migration"))) {
                for(var p:paths.filter(p->p.toString().endsWith(".sql")).sorted(Comparator.comparingInt(p->Integer.parseInt(p.getFileName().toString().split("__")[0].substring(1)))).toList())jdbc.execute(Files.readString(p));
            }
        }
        venues=new VenueManagement(new VenueManagementRepository(jdbc));
        movies=new AdminMovies(new AdminMovieRepository(new NamedParameterJdbcTemplate(jdbc)),new MovieSchedules(jdbc));
    }
    static UUID layout(int seats) {
        UUID id=jdbc.queryForObject("insert into movie_app.seat_layouts(name) values (?) returning id",UUID.class,UUID.randomUUID().toString());
        for(int n=1;n<=seats;n++)jdbc.update("insert into movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y) values (?,?,'A',?,?,0)",id,"A"+n,n,n);
        return id;
    }
    static Fixture fixture() {
        // Other suites can truncate settings through their synthetic actors; keep
        // this independent while preserving any existing immutable publication.
        jdbc.execute("""
            do $$ begin if not exists(select 1 from movie_app.current_system_settings) then
            with v as (insert into movie_app.system_setting_versions(max_seats,m_seat_holds,m_movie_gap,m_refund,source)
            values(10,10,15,180,'INITIAL_OWNER_POLICY') returning id) insert into movie_app.current_system_settings select true,id from v;
            end if; end $$
            """);
        UUID location=jdbc.queryForObject("insert into movie_app.locations(name,code) values ('Race district',?) returning id",UUID.class,UUID.randomUUID().toString());
        UUID cinema=jdbc.queryForObject("insert into movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes) values (?,'Race cinema','Synthetic',0,0) returning id",UUID.class,location);
        UUID layout=layout(2);
        UUID hall=tx.execute(s->venues.createHall(new VenueManagement.HallInput(cinema,layout,"Race Hall")).id());
        UUID movie=jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values (?,'Race film','Synthetic',60,'P','https://example.test/p.png') returning id",UUID.class,UUID.randomUUID().toString());
        return new Fixture(movie,cinema,hall,layout);
    }
    static UUID screening(Fixture f,String status) {
        return jdbc.queryForObject("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status) values (?,?,clock_timestamp()+interval '1 day',100,?) returning id",UUID.class,f.movie(),f.hall(),status);
    }
    static void awaitBlocked(int parent,AtomicInteger worker,CountDownLatch ready) {
        try { assertTrue(ready.await(5,TimeUnit.SECONDS),"Worker must acquire its independent connection"); }
        catch(InterruptedException ex) { Thread.currentThread().interrupt();throw new AssertionError(ex); }
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(System.nanoTime()<deadline) {
            if(Boolean.TRUE.equals(jdbc.queryForObject("select ? = any(pg_blocking_pids(?))",Boolean.class,parent,worker.get())))return;
            Thread.yield();
        }
        fail("Expected native row-lock contention was not observed");
    }
    static void workerReady(AtomicInteger pid,CountDownLatch ready) {
        jdbc.execute("set local statement_timeout='6s'");
        pid.set(jdbc.queryForObject("select pg_backend_pid()",Integer.class));ready.countDown();
    }
    @Test void layoutAssignmentCommitsBeforeWaitingFirstShowtime() throws Exception {
        Fixture f=fixture();UUID replacement=layout(3);
        try(var executor=Executors.newSingleThreadExecutor()) {
            var waiting=new AtomicReference<Future<UUID>>();var pid=new AtomicInteger();var ready=new CountDownLatch(1);
            tx.executeWithoutResult(s->{
                int parent=jdbc.queryForObject("select pg_backend_pid()",Integer.class);
                venues.assign(f.hall(),new VenueManagement.LayoutInput(f.cinema(),replacement));
                waiting.set(executor.submit(()->tx.execute(w->{workerReady(pid,ready);return screening(f,"DRAFT");})));
                awaitBlocked(parent,pid,ready);
            });
            assertNotNull(waiting.get().get(10,TimeUnit.SECONDS));
        }
        assertEquals(replacement,jdbc.queryForObject("select seat_layout_id from movie_app.halls where id=?",UUID.class,f.hall()));
        assertEquals(3,jdbc.queryForObject("select count(*) from movie_app.seats where hall_id=?",Integer.class,f.hall()));
        assertNotNull(jdbc.queryForObject("select layout_locked_at from movie_app.halls where id=?",java.sql.Timestamp.class,f.hall()));
    }
    @Test void firstShowtimeCommitsBeforeWaitingLayoutChange() throws Exception {
        Fixture f=fixture();UUID replacement=layout(3);
        try(var executor=Executors.newSingleThreadExecutor()) {
            var waiting=new AtomicReference<Future<Boolean>>();var pid=new AtomicInteger();var ready=new CountDownLatch(1);
            tx.executeWithoutResult(s->{
                int parent=jdbc.queryForObject("select pg_backend_pid()",Integer.class);
                screening(f,"REMOVED");
                waiting.set(executor.submit(()->{
                    try {tx.executeWithoutResult(w->{workerReady(pid,ready);venues.assign(f.hall(),new VenueManagement.LayoutInput(f.cinema(),replacement));});return false;}
                    catch(VenueManagement.Conflict expected){return true;}
                }));
                awaitBlocked(parent,pid,ready);
            });
            assertTrue(waiting.get().get(10,TimeUnit.SECONDS));
        }
        assertEquals(f.layout(),jdbc.queryForObject("select seat_layout_id from movie_app.halls where id=?",UUID.class,f.hall()));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.seats where hall_id=?",Integer.class,f.hall()));
    }
    @Test void archiveSerializesAgainstConcurrentShowtimeCreation() throws Exception {
        Fixture f=fixture();
        try(var executor=Executors.newSingleThreadExecutor()) {
            var waiting=new AtomicReference<Future<Boolean>>();var pid=new AtomicInteger();var ready=new CountDownLatch(1);
            tx.executeWithoutResult(s->{
                int parent=jdbc.queryForObject("select pg_backend_pid()",Integer.class);movies.archive(f.movie());
                waiting.set(executor.submit(()->{
                    try {tx.executeWithoutResult(w->{workerReady(pid,ready);screening(f,"PUBLISHED");});return false;}
                    catch(org.springframework.dao.DataAccessException expected){return expected.getMostSpecificCause().getMessage().contains("Archived Movie");}
                }));
                awaitBlocked(parent,pid,ready);
            });
            assertTrue(waiting.get().get(10,TimeUnit.SECONDS));
        }
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.showtimes where movie_id=?",Integer.class,f.movie()));
        assertEquals("ARCHIVED",jdbc.queryForObject("select status from movie_app.movies where id=?",String.class,f.movie()));
    }
    @Test void removedDeletedShowtimeNeverUnlocksHallTemplateOrPhysicalSeats() {
        Fixture f=fixture();UUID replacement=layout(3);UUID showtime=screening(f,"DRAFT");
        jdbc.update("update movie_app.showtimes set status='REMOVED' where id=?",showtime);
        jdbc.update("delete from movie_app.showtimes where id=?",showtime);
        assertThrows(VenueManagement.Conflict.class,()->tx.execute(s->venues.assign(f.hall(),new VenueManagement.LayoutInput(f.cinema(),replacement))));
        assertThrows(Exception.class,()->jdbc.update("update movie_app.halls set seat_layout_id=? where id=?",replacement,f.hall()));
        assertThrows(Exception.class,()->jdbc.update("update movie_app.halls set layout_locked_at=null where id=?",f.hall()));
        assertThrows(Exception.class,()->jdbc.update("delete from movie_app.seats where hall_id=?",f.hall()));
        assertThrows(Exception.class,()->jdbc.update("update movie_app.seat_layout_positions set position_x=position_x+1 where seat_layout_id=?",f.layout()));
        assertThrows(Exception.class,()->jdbc.update("insert into movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y) values (?,'B1','B',1,0,1)",f.layout()));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.seats where hall_id=?",Integer.class,f.hall()));
    }
    @Test void archivingAtShowtimeStartKeepsOriginalConfirmedTicket() throws Exception {
        UUID customer=jdbc.queryForObject("insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at) values (?,'synthetic-hash','Historical Customer','CUSTOMER','ACTIVE',now()) returning id",UUID.class,UUID.randomUUID()+"@example.test");
        String purchase=Files.readString(Path.of("src/test/resources/g2-purchase.sql"))
            .replace("now()+interval '4 hours'","clock_timestamp()+interval '2 seconds'");
        jdbc.execute(purchase.formatted(customer));
        var stored=jdbc.queryForMap("select t.* from movie_app.tickets t join movie_app.bookings b on b.id=t.booking_id where b.customer_id=?",customer);
        UUID showtime=jdbc.queryForObject("select showtime_id from movie_app.bookings where customer_id=?",UUID.class,customer);
        UUID movie=jdbc.queryForObject("select movie_id from movie_app.showtimes where id=?",UUID.class,showtime);
        // Synchronize on the exact recorded business boundary, not an arbitrary sleep.
        jdbc.queryForList("select pg_sleep_until(starts_at) from movie_app.showtimes where id=?",showtime);
        tx.executeWithoutResult(s->movies.archive(movie));
        assertEquals("ARCHIVED",jdbc.queryForObject("select status from movie_app.movies where id=?",String.class,movie));
        var after=jdbc.queryForMap("select * from movie_app.tickets where id=?",stored.get("id"));
        assertArrayEquals((byte[])stored.remove("qr_token_ciphertext"),(byte[])after.remove("qr_token_ciphertext"));
        assertEquals(stored,after);
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.tickets t join movie_app.bookings b on b.id=t.booking_id join movie_app.showtimes s on s.id=b.showtime_id join movie_app.movies m on m.id=s.movie_id where m.id=?",Integer.class,movie));
    }
    @Test void archivedMovieRejectsNewScreeningsInEveryStateWithoutLockingUnusedHall() {
        Fixture f=fixture();tx.executeWithoutResult(s->movies.archive(f.movie()));
        for(String state:List.of("DRAFT","PUBLISHED","REMOVED")) {
            var failure=assertThrows(org.springframework.dao.DataAccessException.class,()->screening(f,state));
            assertTrue(failure.getMostSpecificCause().getMessage().contains("Archived Movie"));
        }
        assertNull(jdbc.queryForObject("select layout_locked_at from movie_app.halls where id=?",java.sql.Timestamp.class,f.hall()));
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.showtimes where hall_id=?",Integer.class,f.hall()));
    }
    @Test void crossingStartDuringTransactionDoesNotRewritePastScreeningOrBlockArchive() {
        Fixture f=fixture();UUID showtime=jdbc.queryForObject("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price) values (?,?,clock_timestamp()+interval '2 seconds',100) returning id",UUID.class,f.movie(),f.hall());
        var original=jdbc.queryForMap("select starts_at,ends_at,buffer_ends_at,captured_movie_gap from movie_app.showtimes where id=?",showtime);
        tx.executeWithoutResult(s->{
            assertTrue(Boolean.TRUE.equals(jdbc.queryForObject("select starts_at>now() from movie_app.showtimes where id=?",Boolean.class,showtime)));
            jdbc.queryForList("select pg_sleep_until(starts_at) from movie_app.showtimes where id=?",showtime);
            movies.edit(f.movie(),new AdminMovies.Create("Edited past film",UUID.randomUUID().toString(),"Updated",new java.math.BigDecimal(90),"P","https://example.test/p.png",null,List.of("Drama")));
            movies.archive(f.movie());
        });
        assertEquals(original,jdbc.queryForMap("select starts_at,ends_at,buffer_ends_at,captured_movie_gap from movie_app.showtimes where id=?",showtime));
        assertEquals("ARCHIVED",jdbc.queryForObject("select status from movie_app.movies where id=?",String.class,f.movie()));
    }
}
