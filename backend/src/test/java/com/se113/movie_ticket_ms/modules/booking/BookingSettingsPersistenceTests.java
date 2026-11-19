package com.se113.movie_ticket_ms.modules.booking;

import com.se113.movie_ticket_ms.modules.booking.application.BookingSettings;
import com.se113.movie_ticket_ms.modules.booking.infrastructure.BookingSettingsRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

/** Destructive setup is restricted to the explicitly named disposable loopback database. */
@EnabledIfEnvironmentVariable(named = "G1_TEST_DB_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:15433/g1_tests")
class BookingSettingsPersistenceTests {
    static JdbcTemplate jdbc;
    static TransactionTemplate tx;
    static BookingSettingsRepository repository;
    static UUID admin, customer;
    static Map<String,Object> beforeV6;
    static final List<String> MIGRATIONS = List.of("V1__movie_ticket_schema.sql", "V2__account_suspense_status.sql",
        "V3__versioned_settings_and_counter_sales.sql", "V4__refunds_and_admission_rights.sql", "V5__reporting_and_retention_evidence.sql");

    @BeforeAll static void setup() throws Exception {
        DataSource dataSource = new DriverManagerDataSource(System.getenv("G1_TEST_DB_URL"), "g1_tests", "g1_tests_local_only");
        jdbc = new JdbcTemplate(dataSource);
        tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        tx.setTimeout(15);
        repository = new BookingSettingsRepository(jdbc);
        jdbc.execute("drop schema if exists movie_app cascade");
        for (String name : MIGRATIONS) jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration", name)));
        admin = actor("ADMIN"); customer = actor("CUSTOMER");
        change(12, 5, 7, 60);
        var prior = fixture();
        beforeV6 = hold(prior, prior.seats().subList(0,1));
        jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V6__finite_settings_timestamps.sql")));
    }

    static UUID actor(String role) {
        return jdbc.queryForObject("""
            insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
            values (?, 'synthetic-unusable-hash', 'Fixture', ?, 'ACTIVE', now()) returning id
            """, UUID.class, UUID.randomUUID() + "@example.test", role);
    }
    @BeforeEach void defaults() { change(10, 10, 15, 180); }
    static BookingSettings.Version change(int max, int hold, int gap, int refund) {
        return tx.execute(s -> repository.change(admin, repository.current(false).version(), new BookingSettings.Values(max, hold, gap, refund)));
    }
    record Fixture(UUID hall, UUID movie, UUID showtime, List<UUID> seats) {}
    static Fixture fixture() {
        UUID location = jdbc.queryForObject("insert into movie_app.locations(name,code) values ('Fixture',?) returning id", UUID.class, UUID.randomUUID().toString());
        UUID cinema = jdbc.queryForObject("insert into movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes) values (?,'Fixture','Fixture',600,60) returning id", UUID.class, location);
        UUID layout = jdbc.queryForObject("insert into movie_app.seat_layouts(name) values (?) returning id", UUID.class, UUID.randomUUID().toString());
        UUID hall = jdbc.queryForObject("insert into movie_app.halls(cinema_id,seat_layout_id,name) values (?,?,'Fixture') returning id", UUID.class, cinema, layout);
        var seats = new ArrayList<UUID>();
        for (int n = 1; n <= 12; n++) seats.add(jdbc.queryForObject("""
            with p as (insert into movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y)
              values (?,?,'A',?, ?,0) returning id)
            insert into movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code)
              select ?,?,id,? from p returning id
            """, UUID.class, layout, "A" + n, n, n, hall, layout, "A" + n));
        UUID movie = jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values (?,'Fixture','Fixture',120,'P','fixture://poster') returning id", UUID.class, UUID.randomUUID().toString());
        UUID showtime = screening(hall, movie, Instant.now().plusSeconds(14400));
        jdbc.update("insert into movie_app.showtime_seats(showtime_id,hall_id,seat_id) select ?,?,id from movie_app.seats where hall_id=?", showtime, hall, hall);
        return new Fixture(hall, movie, showtime, seats);
    }
    static UUID screening(UUID hall, UUID movie, Instant start) {
        return jdbc.queryForObject("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price) values (?,?,?::timestamptz,100) returning id", UUID.class, movie, hall, start.toString());
    }
    static Map<String,Object> hold(Fixture f, List<UUID> seats) {
        return tx.execute(status -> {
            var b = jdbc.queryForMap("""
                insert into movie_app.bookings(customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount)
                values (?,?,?,now(),now()+interval '10 minutes',?) returning *
                """, customer, f.showtime(), seats.size(), seats.size()*100);
            for (UUID seat : seats) {
                jdbc.update("insert into movie_app.booking_seats values (?,?,?,100)", b.get("id"), f.showtime(), seat);
                int acquired = jdbc.update("update movie_app.showtime_seats set state='HELD', booking_id=?, hold_expires_at=? where showtime_id=? and seat_id=? and state='AVAILABLE'",
                    b.get("id"), b.get("hold_expires_at"), f.showtime(), seat);
                if (acquired != 1) throw new IllegalStateException("Seat unavailable");
            }
            return b;
        });
    }

    @Test void oldAndNewRecordsKeepOneVersionAndOriginalDeadlines() {
        Fixture f = fixture();
        var first = hold(f, f.seats().subList(0, 1));
        var version = change(12, 5, 7, 60);
        var second = hold(f, f.seats().subList(1, 2));
        assertEquals(first, jdbc.queryForMap("select * from movie_app.bookings where id=?", first.get("id")));
        assertEquals(version.version(), ((Number)second.get("settings_version_id")).longValue());
        assertEquals(12, ((Number)second.get("captured_max_seats")).intValue());
        assertEquals(60, ((Number)second.get("captured_refund_minutes")).intValue());
        assertEquals(300_000, ((java.sql.Timestamp)second.get("hold_expires_at")).getTime() - ((java.sql.Timestamp)second.get("hold_started_at")).getTime());
        assertThrows(Exception.class, () -> jdbc.update("update movie_app.bookings set hold_expires_at=hold_expires_at+interval '1 minute' where id=?", first.get("id")));
        assertThrows(Exception.class, () -> jdbc.update("update movie_app.bookings set captured_refund_minutes=1 where id=?", first.get("id")));
    }

    @Test void precedingBufferAndEditedShowtimeRetainSnapshots() {
        Fixture f = fixture();
        var old = jdbc.queryForMap("select * from movie_app.showtimes where id=?", f.showtime());
        change(12, 5, 7, 60);
        Instant end = ((java.sql.Timestamp)old.get("ends_at")).toInstant();
        assertThrows(Exception.class, () -> screening(f.hall(), f.movie(), end.plusSeconds(14*60)));
        UUID next = screening(f.hall(), f.movie(), end.plusSeconds(15*60));
        assertEquals(7, jdbc.queryForObject("select captured_movie_gap::int from movie_app.showtimes where id=?", Integer.class, next));
        Instant nextEnd = jdbc.queryForObject("select ends_at from movie_app.showtimes where id=?", java.sql.Timestamp.class, next).toInstant();
        assertThrows(Exception.class, () -> screening(f.hall(), f.movie(), nextEnd.plusSeconds(6*60)));
        assertDoesNotThrow(() -> screening(f.hall(), f.movie(), nextEnd.plusSeconds(7*60)));
        jdbc.update("update movie_app.showtimes set base_price=200 where id=?", f.showtime());
        assertEquals(15, jdbc.queryForObject("select captured_movie_gap::int from movie_app.showtimes where id=?", Integer.class, f.showtime()));
        assertThrows(Exception.class, () -> jdbc.update("update movie_app.showtimes set captured_movie_gap=7 where id=?", f.showtime()));
    }

    @Test void staleWriteAndInvalidMixedUpdatePublishNothing() {
        var old = repository.current(false);
        change(12, 5, 7, 60);
        long count = jdbc.queryForObject("select count(*) from movie_app.system_setting_versions", Long.class);
        assertThrows(BookingSettings.Conflict.class, () -> tx.execute(s -> repository.change(admin, old.version(), new BookingSettings.Values(4,5,6,7))));
        long current = repository.current(false).version();
        assertThrows(Exception.class, () -> jdbc.queryForObject("select movie_app.change_system_settings(?,?,12,0,7,60)", Long.class, admin, current));
        assertEquals(count, jdbc.queryForObject("select count(*) from movie_app.system_setting_versions", Long.class));
        assertEquals(current, repository.current(false).version());
    }

    @Test void incrementalMigrationPreservesGenuineSnapshotAndRejectsInfiniteTimes() {
        assertEquals(beforeV6, jdbc.queryForMap("select * from movie_app.bookings where id=?", beforeV6.get("id")));
        assertEquals(60, ((Number)beforeV6.get("captured_refund_minutes")).intValue());
        assertEquals("CAPTURED", beforeV6.get("settings_provenance"));
        assertThrows(Exception.class, () -> jdbc.update("insert into movie_app.system_setting_versions(max_seats,m_seat_holds,m_movie_gap,m_refund,source,effective_at) values (10,10,15,180,'INITIAL_OWNER_POLICY','infinity')"));
        var f = fixture();
        long count = jdbc.queryForObject("select count(*) from movie_app.showtimes", Long.class);
        assertThrows(Exception.class, () -> jdbc.update("insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price) values (?,?,'294276-12-31 23:59:59+00',100)", f.movie(), f.hall()));
        assertEquals(count, jdbc.queryForObject("select count(*) from movie_app.showtimes", Long.class));
    }

    static void awaitBlocked(int pid) {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            while (!Boolean.TRUE.equals(jdbc.queryForObject("select cardinality(pg_blocking_pids(?))>0", Boolean.class, pid))) Thread.yield();
        });
    }
    @Test void publicationWaitsForCapturedCreationAndNewCinemaUsesNewVersion() throws Exception {
        long original = repository.current(false).version();
        var locked = new CountDownLatch(1); var release = new CountDownLatch(1);
        var pid = new CompletableFuture<Integer>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var creator = pool.submit(() -> tx.execute(s -> {
                assertEquals(original, repository.current(true).version());
                Fixture f = fixture();
                locked.countDown();
                try { if (!release.await(12, TimeUnit.SECONDS)) throw new IllegalStateException("test gate timeout"); }
                catch (InterruptedException ex) { throw new RuntimeException(ex); }
                return f;
            }));
            assertTrue(locked.await(10, TimeUnit.SECONDS));
            var writer = pool.submit(() -> tx.execute(s -> {
                pid.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                return repository.change(admin, original, new BookingSettings.Values(12,5,7,60));
            }));
            try { awaitBlocked(pid.get(10, TimeUnit.SECONDS)); } finally { release.countDown(); }
            var old = creator.get(15, TimeUnit.SECONDS);
            var published = writer.get(15, TimeUnit.SECONDS);
            assertEquals(original, jdbc.queryForObject("select settings_version_id from movie_app.showtimes where id=?", Long.class, old.showtime()));
            assertEquals(15, jdbc.queryForObject("select captured_movie_gap::int from movie_app.showtimes where id=?", Integer.class, old.showtime()));
            var newer = fixture();
            assertEquals(published.version(), jdbc.queryForObject("select settings_version_id from movie_app.showtimes where id=?", Long.class, newer.showtime()));
            assertEquals(7, jdbc.queryForObject("select captured_movie_gap::int from movie_app.showtimes where id=?", Integer.class, newer.showtime()));
        } finally { release.countDown(); }
    }
    @Test void creationWaitsForConcurrentPublicationThenCapturesWholeVersion() throws Exception {
        Fixture f = fixture();
        var locked = new CountDownLatch(1); var release = new CountDownLatch(1);
        var pid = new CompletableFuture<Integer>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var writer = pool.submit(() -> tx.execute(s -> {
                var version = repository.change(admin, repository.current(false).version(), new BookingSettings.Values(12,5,7,60));
                locked.countDown();
                try { if (!release.await(12, TimeUnit.SECONDS)) throw new IllegalStateException("test gate timeout"); }
                catch (InterruptedException ex) { throw new RuntimeException(ex); }
                return version;
            }));
            assertTrue(locked.await(10, TimeUnit.SECONDS));
            var creator = pool.submit(() -> tx.execute(s -> {
                pid.complete(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
                return hold(f, f.seats().subList(0,1));
            }));
            try { awaitBlocked(pid.get(10, TimeUnit.SECONDS)); } finally { release.countDown(); }
            var published = writer.get(15, TimeUnit.SECONDS);
            var created = creator.get(15, TimeUnit.SECONDS);
            assertEquals(published.version(), ((Number)created.get("settings_version_id")).longValue());
            assertEquals(12, ((Number)created.get("captured_max_seats")).intValue());
            assertEquals(5, ((Number)created.get("captured_hold_minutes")).intValue());
            assertEquals(60, ((Number)created.get("captured_refund_minutes")).intValue());
        } finally { release.countDown(); }
    }
}
