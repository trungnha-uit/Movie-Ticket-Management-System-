package com.se113.movie_ticket_ms.modules.scheduling;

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
 * REQUIRED boundaries and use only the fixed disposable loopback g4_tests DB.
 */
@EnabledIfEnvironmentVariable(named="G4_TEST_DB_URL",matches="jdbc:postgresql://127\\.0\\.0\\.1:15433/g4_tests")
class G4PersistenceTests {
    static JdbcTemplate jdbc;
    static TransactionTemplate tx;
    static VenueManagement venues;
    static AdminMovies movies;
    record Fixture(UUID movie,UUID cinema,UUID hall,UUID layout) {}
    @BeforeAll static void setup() throws Exception {
        var source=new DriverManagerDataSource(System.getenv("G4_TEST_DB_URL"),"g1_tests","g1_tests_local_only");
        jdbc=new JdbcTemplate(source);
        tx=new TransactionTemplate(new DataSourceTransactionManager(source));tx.setTimeout(10);
        assertEquals("g4_tests",jdbc.queryForObject("select current_database()",String.class));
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
        UUID movie=jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values (?,'Race film','Synthetic',120,'P','https://example.test/p.png') returning id",UUID.class,UUID.randomUUID().toString());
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
    @Test void databaseExclusionRejectsConcurrentDifferentMoviesEvenWithoutApplicationChecks() throws Exception {
        Fixture f=fixture();
        UUID other=jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values (?,'Other','Synthetic',120,'P','https://example.test/p.png') returning id",UUID.class,UUID.randomUUID().toString());
        Fixture competitor=new Fixture(other,f.cinema(),f.hall(),f.layout());
        try(var executor=Executors.newSingleThreadExecutor()) {
            var waiting=new AtomicReference<Future<String>>();var pid=new AtomicInteger();var ready=new CountDownLatch(1);
            tx.executeWithoutResult(s->{
                int parent=jdbc.queryForObject("select pg_backend_pid()",Integer.class);screening(f,"PUBLISHED");
                waiting.set(executor.submit(()->{
                    try {tx.executeWithoutResult(w->{workerReady(pid,ready);screening(competitor,"DRAFT");});return "accepted";}
                    catch(org.springframework.dao.DataAccessException expected){return expected.getMostSpecificCause() instanceof java.sql.SQLException sql?sql.getSQLState():"unknown";}
                }));
                awaitBlocked(parent,pid,ready);
            });
            assertEquals("23P01",waiting.get().get(10,TimeUnit.SECONDS));
        }
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.showtimes where hall_id=?",Integer.class,f.hall()));
    }
}
