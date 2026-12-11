package com.se113.movie_ticket_ms.modules.booking;

import com.se113.movie_ticket_ms.modules.booking.application.*;
import com.se113.movie_ticket_ms.modules.payment.application.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.util.ReflectionTestUtils.getField;
import static org.springframework.test.util.ReflectionTestUtils.setField;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named="G6_TEST_DB_URL",matches="jdbc:postgresql://127\\.0\\.0\\.1:15433/(g6_tests|g10_tests)")
class G6IntegrationTests {
    static final JsonMapper JSON=JsonMapper.builder().build();
    static final Map<UUID,PaymentProvider.Order> orders=new ConcurrentHashMap<>();
    static final Map<UUID,PaymentProvider.Evidence> outcomes=new ConcurrentHashMap<>();
    static final AtomicInteger creates=new AtomicInteger();
    static final AtomicInteger refunds=new AtomicInteger();
    static final Map<String,Map<String,Object>> refunded=new ConcurrentHashMap<>();
    static volatile boolean loseRefundResponse;
    static volatile boolean safeRefundFailure;
    static final com.sun.net.httpserver.HttpServer provider;
    static {
        try{
            provider=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
            provider.createContext("/",exchange->{
                if(!"Bearer fixture-secret".equals(exchange.getRequestHeaders().getFirst("Authorization"))){exchange.sendResponseHeaders(401,-1);exchange.close();return;}
                String path=exchange.getRequestURI().getPath();Object response;
                if(path.startsWith("/refunds/")){
                    String key=path.split("/")[2];
                    if(exchange.getRequestMethod().equals("POST")){
                        refunds.incrementAndGet();var order=JSON.readValue(new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8),PaymentProvider.Order.class);
                        refunded.putIfAbsent(key,safeRefundFailure ?
                            Map.of("status","FAILED","reference",key,"amount",order.amount(),"currency",order.currency(),
                                "no_operation_can_succeed",true,"no_money_returned",true) :
                            Map.of("status","SUCCESS","reference",key,"occurredAt",java.time.Instant.now(),"amount",order.amount(),"currency",order.currency()));
                    }
                    response=refunded.get(key);
                    if(loseRefundResponse&&exchange.getRequestMethod().equals("POST")){
                        var uncertain=new HashMap<>(refunded.get(key));uncertain.put("status","UNKNOWN");uncertain.remove("occurredAt");response=uncertain;
                    }
                }else if(path.equals("/orders")){
                    var order=JSON.readValue(new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8),PaymentProvider.Order.class);
                    creates.incrementAndGet();orders.putIfAbsent(order.attemptId(),order);
                    response=new PaymentProvider.Checkout(order.attemptId().toString(),null,null);
                }else{
                    UUID id=UUID.fromString(path.split("/")[2]);var o=orders.get(id);
                    response=outcomes.getOrDefault(id,new PaymentProvider.Evidence(null,id,o.bookingId(),id.toString(),null,o.amount(),o.currency(),"TEST","PENDING",null));
                    if(path.endsWith("/cancel")&&((PaymentProvider.Evidence)response).status().equals("PENDING")){
                        response=new PaymentProvider.Evidence("cancel:"+id,id,o.bookingId(),id.toString(),null,o.amount(),o.currency(),"TEST","CANCELLED",null);
                        outcomes.put(id,(PaymentProvider.Evidence)response);
                    }
                }
                byte[] body=JSON.writeValueAsBytes(response);exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();
            });provider.start();
        }catch(Exception ex){throw new ExceptionInInitializerError(ex);}
    }
    @DynamicPropertySource static void config(DynamicPropertyRegistry r){
        r.add("payment.sepay.enabled",()->"false");r.add("payment.paypal.enabled",()->"false");
        r.add("spring.datasource.url",()->System.getenv("G6_TEST_DB_URL"));r.add("spring.datasource.username",()->"g1_tests");r.add("spring.datasource.password",()->"g1_tests_local_only");
        r.add("reporting.first-opening",()->"2020-01-01");
        r.add("reporting.opening-source",()->"isolated-opening-register");
        r.add("booking.expiration.enabled",()->"false");r.add("payment.reconciliation.enabled",()->"false");
        r.add("payment.fake.enabled",()->"true");r.add("payment.fake.url",()->"http://127.0.0.1:"+provider.getAddress().getPort());r.add("payment.fake.secret",()->"fixture-secret");
        r.add("tickets.qr-keys",()->"{\"g6\":\""+Base64.getEncoder().encodeToString(new byte[32])+"\"}");r.add("tickets.qr-active-version",()->"g6");
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired SeatHolds holds;
    @Autowired BookingPayments payments;
    @Autowired PaymentOperations operations;
    @Autowired HoldExpiration expiration;
    @Autowired MockMvc mvc;
    @Autowired org.springframework.transaction.PlatformTransactionManager manager;
    @Autowired com.se113.movie_ticket_ms.modules.tickets.infrastructure.TicketQrTokens qr;
    UUID actor,showtime,cinema;List<UUID> seats;
    @BeforeAll static void schema(@Autowired JdbcTemplate jdbc)throws Exception{
        assertTrue(Set.of("g6_tests", "g10_tests").contains(jdbc.queryForObject("select current_database()", String.class)));
        if(Boolean.FALSE.equals(jdbc.queryForObject("select exists(select 1 from pg_namespace where nspname='movie_app')",Boolean.class))){
            try(var paths=Files.list(Path.of("src/main/resources/db/migration"))){for(var p:paths.filter(p->p.toString().endsWith(".sql")).sorted(Comparator.comparingInt(p->Integer.parseInt(p.getFileName().toString().split("__")[0].substring(1)))).toList())jdbc.execute(Files.readString(p));}
        }
        else if(!jdbc.queryForObject("select pg_get_functiondef('movie_app.guard_financial_source()'::regprocedure)",String.class).contains("ELSIF v.amount=p.provider_amount"))
            jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V13__original_vnd_system_reversal.sql")));
        if (Boolean.FALSE.equals(jdbc.queryForObject("""
                select exists(select 1 from information_schema.columns
                where table_schema='movie_app' and table_name='ticket_validation_logs' and column_name='remaining_after')
                """, Boolean.class)))
            jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V14__check_in_receipt_remaining_admissions.sql")));
        if (Boolean.FALSE.equals(jdbc.queryForObject("""
                select exists(select 1 from information_schema.columns
                where table_schema='movie_app' and table_name='bookings' and column_name='counter_cinema_id')
                """, Boolean.class)))
            jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V15__counter_cinema_and_whole_group.sql")));

        if (Boolean.FALSE.equals(jdbc.queryForObject("""
                select exists(select 1 from information_schema.columns
                where table_schema='movie_app' and table_name='refund_requests' and column_name='decision_request_id')
                """, Boolean.class)))
            jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V16__customer_refund_dispatch_and_quotes.sql")));

        if (jdbc.queryForObject("select to_regclass('movie_app.actual_financial_sources') is null", Boolean.class))
            jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V17__report_closing_and_captured_basis.sql")));
        if (jdbc.queryForObject("select to_regprocedure('movie_app.concessions_total(jsonb)') is null", Boolean.class))
            jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V18__online_checkout_concessions.sql")));
        if (!jdbc.queryForObject("select pg_get_functiondef('movie_app.customer_refund_quote(uuid,uuid)'::regprocedure)",String.class).contains("concessions_amount"))
            jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V19__concession_refund_provider_quote.sql")));
        if (jdbc.queryForObject("select to_regprocedure('movie_app.guard_manual_customer_refund()') is null", Boolean.class))
            jdbc.execute(Files.readString(Path.of("src/main/resources/db/migration/V20__manual_customer_refunds.sql")));

    }
    @BeforeEach void fixture(){
        creates.set(0);refunds.set(0);orders.clear();outcomes.clear();refunded.clear();loseRefundResponse=false;safeRefundFailure=false;
        jdbc.execute("truncate movie_app.users,movie_app.movies,movie_app.locations,movie_app.seat_layouts cascade");
        jdbc.execute("with v as (insert into movie_app.system_setting_versions(max_seats,m_seat_holds,m_movie_gap,m_refund,source) values(10,10,15,180,'INITIAL_OWNER_POLICY') returning id) insert into movie_app.current_system_settings select true,id from v");
        actor=customer("buyer");
        UUID location=jdbc.queryForObject("insert into movie_app.locations(name,code) values('G6','g6') returning id",UUID.class);
        cinema=jdbc.queryForObject("insert into movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes) values(?,'G6 cinema','Test',60,60) returning id",UUID.class,location);
        UUID layout=jdbc.queryForObject("insert into movie_app.seat_layouts(name) values('G6 layout') returning id",UUID.class);
        for(int n=1;n<=2;n++)jdbc.update("insert into movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y) values(?,?,'A',?,?,0)",layout,"A"+n,n,n);
        UUID hall=jdbc.queryForObject("insert into movie_app.halls(cinema_id,seat_layout_id,name) values(?,?,'G6 Hall') returning id",UUID.class,cinema,layout);
        jdbc.update("insert into movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code) select ?,seat_layout_id,id,seat_code from movie_app.seat_layout_positions where seat_layout_id=?",hall,layout);
        UUID movie=jdbc.queryForObject("insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url) values('g6','G6 film','Test',120,'P','https://example.test/poster') returning id",UUID.class);
        showtime=jdbc.queryForObject("insert into movie_app.showtimes(movie_id,hall_id,starts_at,ends_at,base_price,currency,status) values(?,?,clock_timestamp()+interval '1 day',clock_timestamp()+interval '1 day 2 hours',125000,'VND','PUBLISHED') returning id",UUID.class,movie,hall);
        jdbc.update("insert into movie_app.showtime_seats(showtime_id,hall_id,seat_id) select ?,hall_id,id from movie_app.seats where hall_id=?",showtime,hall);
        seats=jdbc.query("select seat_id from movie_app.showtime_seats where showtime_id=? order by seat_id",(r,n)->r.getObject(1,UUID.class),showtime);
    }
    UUID customer(String name){return jdbc.queryForObject("insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at) values(?,'synthetic-hash',?,'CUSTOMER','ACTIVE',now()) returning id",UUID.class,name+"@example.test",name);}
    UUID hold(){return holds.confirm(actor,UUID.randomUUID(),new SeatHolds.Selection(showtime,seats)).id();}

    @Test void adminProvisionsOneStaffAccountWithPasswordLoginAndNoCinema() throws Exception {
        UUID admin = actor("provisioner", "ADMIN");
        var gate = new CyclicBarrier(2);
        String route = "/api/v1/admin/users/staff";
        String password = "StaffExample42";
        try (var executor = Executors.newFixedThreadPool(2)) {
            var attempts = new ArrayList<Future<org.springframework.test.web.servlet.MvcResult>>();
            for (String email : List.of("NewStaff@Example.test", "newstaff@example.test")) {
                attempts.add(executor.submit(() -> {
                    var auth = principal(admin, "ADMIN");
                    gate.await(10, TimeUnit.SECONDS);
                    return mvc.perform(post(route).with(auth).with(csrf()).contentType("application/json")
                        .content(JSON.writeValueAsString(Map.of("fullName", " New Staff ", "email", email,
                            "password", password, "role", "ADMIN")))).andReturn();
                }));
            }
            var first = attempts.get(0).get(20, TimeUnit.SECONDS);
            var second = attempts.get(1).get(20, TimeUnit.SECONDS);
            assertEquals(List.of(201, 409), java.util.stream.Stream.of(first, second)
                .map(result -> result.getResponse().getStatus()).sorted().toList());
            var created = body(first.getResponse().getStatus() == 201 ? first : second);
            assertEquals("CINEMA_STAFF", created.path("role").asText());
            assertEquals("ACTIVE", created.path("status").asText());
            assertEquals("newstaff@example.test", created.path("email").asText());
            assertEquals("New Staff", created.path("fullName").asText());
            assertFalse(created.path("emailVerified").asBoolean());
            assertFalse(created.has("password"));
            assertFalse(created.has("passwordHash"));
            UUID staffId = UUID.fromString(created.path("id").asText());
            var hash = jdbc.queryForObject("select password_hash from movie_app.users where id=?", String.class, staffId);
            assertTrue(new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().matches(password, hash));
            assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.staff_cinema_assignments where staff_id=?", Integer.class, staffId));
        }
        var login = body(mvc.perform(post("/api/v1/identity/login").with(csrf()).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("email", "newstaff@example.test", "password", password))))
            .andExpect(status().isOk()).andReturn());
        assertEquals("CINEMA_STAFF", login.path("user").path("role").asText());
    }

    PaymentProvider.Evidence evidence(PaymentOperations.Attempt a,String status){
        return new PaymentProvider.Evidence("event:"+status,a.id(),a.bookingId(),a.id().toString(),status.equals("SUCCESS")?"capture:"+a.id():null,a.providerAmount(),a.providerCurrency(),a.environment(),status,status.equals("SUCCESS")?java.time.Instant.now():null);
    }
    @Test void reportingUsesVerifiedOccurrenceAndDeniesUnauthorizedAccess() throws Exception {
        var admin = principal(actor("reports-admin", "ADMIN"), "ADMIN");
        var staff = principal(actor("reports-staff", "CINEMA_STAFF"), "CINEMA_STAFF");
        var path = "/api/v1/admin/reports";
        mvc.perform(get(path + "/options")).andExpect(status().isUnauthorized());
        for (var denied : List.of(principal(actor), staff)) {
            mvc.perform(get(path + "/options").with(denied)).andExpect(status().isForbidden());
            mvc.perform(put(path + "/profit/inputs").with(denied).with(csrf())).andExpect(status().isForbidden());
        }
        var options = body(mvc.perform(get(path + "/options").with(admin)).andExpect(status().isOk()).andReturn());
        assertEquals("isolated-opening-register", options.path("openingSource").asText());
        assertEquals(4, options.path("methods").size());
        mvc.perform(get(path + "/revenue?from=2019-12-31&through=2026-01-01").with(admin))
            .andExpect(status().isBadRequest());

        UUID booking = hold();
        UUID attempt = jdbc.queryForObject("""
            insert into movie_app.payment_attempts(booking_id,provider,provider_environment,payment_method,provider_reference,
                amount,currency,provider_amount,provider_currency,exchange_rate,status,is_active)
            select id,'SEPAY','LIVE','BANK_TRANSFER',gen_random_uuid()::text,total_amount,'VND',total_amount,'VND',1,'SUCCESS',false
            from movie_app.bookings where id=? returning id
            """, UUID.class, booking);
        jdbc.update("""
            insert into movie_app.payment_events(payment_attempt_id,event_type,reported_status,verification_status,
                reported_reference,reported_amount,reported_currency,provider_occurred_at,processed_at)
            select id,'CALLBACK','SUCCESS','VERIFIED',provider_reference,amount,'VND',
                '2026-01-31 17:00:00+00',clock_timestamp() from movie_app.payment_attempts where id=?
            """, attempt);
        jdbc.update("""
            insert into movie_app.financial_events(booking_id,cinema_id,kind,payment_attempt_id,payment_event_id,
                amount_vnd,payment_method,environment,occurred_at,verified_at)
            select p.booking_id,?,'COLLECTION',p.id,e.id,p.amount,p.payment_method,p.provider_environment,
                e.provider_occurred_at,e.processed_at
            from movie_app.payment_attempts p join movie_app.payment_events e on e.payment_attempt_id=p.id where p.id=?
            """, cinema, attempt);
        String feb = path + "/revenue?from=2026-02-01&through=2026-02-01";
        var report = body(mvc.perform(get(feb + "&cinemaId=" + cinema + "&method=BANK_TRANSFER").with(admin))
            .andExpect(status().isOk()).andReturn()).path("report");
        assertEquals(250000, report.path("gross").asInt());
        assertEquals(250000, report.path("average").asInt());
        assertEquals(1, report.path("paidOrders").asInt());
        for (String other : List.of(feb + "&method=CARD", feb + "&method=CASH", path + "/revenue?from=2026-01-31&through=2026-01-31")) {
            assertEquals(0, body(mvc.perform(get(other).with(admin)).andExpect(status().isOk()).andReturn())
                .path("report").path("gross").asInt());
        }
    }

    @Test void profitClosingRejectsConcurrentWriteAndKeepsTheExportedSnapshotStable() throws Exception {
        var admin = principal(actor("closing-admin", "ADMIN"), "ADMIN");
        var otherAdmin = principal(actor("other-closing-admin", "ADMIN"), "ADMIN");
        String path = "/api/v1/admin/reports";
        String month = java.time.YearMonth.now(ReportCalendar.ZONE).minusMonths(2).toString();
        String filter = "?cinemaId=" + cinema + "&month=" + month;
        String close = JSON.writeValueAsString(Map.of("kind","BM23","cinemaId",cinema,"month",month));
        mvc.perform(post(path + "/close").with(admin).contentType("application/json").content(close)).andExpect(status().isForbidden());
        mvc.perform(post(path + "/close").with(admin).with(csrf()).contentType("application/json").content(close)).andExpect(status().isConflict());
        Map<String,Object> recorded = new LinkedHashMap<>();
        for (var entry : Map.of("B",200,"D",300,"E",50,"G1",100,"G2",80,"G3",20,"G4",0).entrySet()) {
            recorded = new LinkedHashMap<>(Map.of("sourceKey",entry.getKey(),"expectedRevision",0,"component",entry.getKey(),
                "amountVnd",entry.getValue(),"occurredOn",month+"-02","reference","=fixture-"+entry.getKey()));
            String input = JSON.writeValueAsString(recorded);
            for (int retry=0;retry<2;retry++) mvc.perform(put(path + "/profit/inputs?cinemaId=" + cinema)
                .with(admin).with(csrf()).contentType("application/json").content(input)).andExpect(status().isOk());
        }
        assertEquals(7, jdbc.queryForObject("select count(*) from movie_app.external_report_inputs", Integer.class));

        try (var writer = java.util.Objects.requireNonNull(jdbc.getDataSource()).getConnection()) {
            writer.setAutoCommit(false);
            try (var statement = writer.createStatement()) {
                statement.execute("lock table movie_app.external_report_inputs in row exclusive mode");
                mvc.perform(post(path + "/close").with(admin).with(csrf()).contentType("application/json").content(close))
                    .andExpect(status().isConflict());
            } finally { writer.rollback(); }
        }

        var snapshot = body(mvc.perform(post(path + "/close").with(admin).with(csrf()).contentType("application/json").content(close))
            .andExpect(status().isOk()).andReturn());
        var view = body(mvc.perform(get(path + "/profit" + filter).with(admin)).andExpect(status().isOk()).andReturn());
        assertEquals(-350, view.path("report").path("totals").path("I").asInt());
        assertEquals(snapshot.path("id").asText(), view.path("report").path("snapshots").get(0).path("id").asText());
        String download = path + "/views/" + view.path("id").asText() + "/xlsx";
        mvc.perform(get(download).with(otherAdmin)).andExpect(status().isConflict());
        recorded.put("expectedRevision", 1);
        recorded.put("amountVnd", 55);
        mvc.perform(put(path + "/profit/inputs?cinemaId=" + cinema).with(admin).with(csrf()).contentType("application/json")
            .content(JSON.writeValueAsString(recorded))).andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.report_allocations where adjustment_reason is not null", Integer.class));
        byte[] bytes = mvc.perform(get(download).with(admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            var sheet = workbook.getSheet("Summary");
            for (var row : sheet) if ("I".equals(row.getCell(0).getStringCellValue())) {
                assertEquals(-350, row.getCell(1).getNumericCellValue());
                return;
            }
            fail("Profit total missing from workbook");
        }
    }

    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void authenticProviderStatusMustMatchEveryImmutableField(org.springframework.boot.test.system.CapturedOutput output)throws Exception{
        UUID booking=hold();var a=payments.start(actor,booking,UUID.randomUUID(),"FAKE");var valid=evidence(a,"SUCCESS");
        var bad=List.of(
            new PaymentProvider.Evidence("bad-amount",a.id(),booking,a.id().toString(),"capture",java.math.BigDecimal.ONE,"VND","TEST","SUCCESS",java.time.Instant.now()),
            new PaymentProvider.Evidence("bad-currency",a.id(),booking,a.id().toString(),"capture",a.providerAmount(),"USD","TEST","SUCCESS",java.time.Instant.now()),
            new PaymentProvider.Evidence("bad-environment",a.id(),booking,a.id().toString(),"capture",a.providerAmount(),"VND","LIVE","SUCCESS",java.time.Instant.now()),
            new PaymentProvider.Evidence("bad-booking",a.id(),UUID.randomUUID(),a.id().toString(),"capture",a.providerAmount(),"VND","TEST","SUCCESS",java.time.Instant.now()),
            new PaymentProvider.Evidence("bad-attempt",UUID.randomUUID(),booking,a.id().toString(),"capture",a.providerAmount(),"VND","TEST","SUCCESS",java.time.Instant.now()),
            new PaymentProvider.Evidence("bad-order",a.id(),booking,"wrong","capture",a.providerAmount(),"VND","TEST","SUCCESS",java.time.Instant.now()),
            new PaymentProvider.Evidence("missing-time",a.id(),booking,a.id().toString(),"capture",a.providerAmount(),"VND","TEST","SUCCESS",null));
        for(var e:bad){outcomes.put(a.id(),e);payments.reconcile(a.id());}
        assertEquals(bad.size(),jdbc.queryForObject("select count(*) from movie_app.payment_events where verification_status='REJECTED'",Integer.class));
        assertEquals("HELD",holds.read(actor,booking).hold().status());assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.tickets",Integer.class));
        String path="/api/v1/payments/webhooks/fake",body="{\"attemptId\":\""+a.id()+"\",\"success\":true}";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).contentType("application/json").content(body))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        outcomes.put(a.id(),valid);
        for(int n=0;n<2;n++)mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).header("Authorization","Bearer fixture-secret").contentType("application/json").content(body))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.payment_events where verification_status='VERIFIED'",Integer.class));
        var ticket = jdbc.queryForMap("select qr_token_ciphertext, qr_key_version, qr_token_hash from movie_app.tickets where booking_id=?", booking);
        String token = qr.recover((byte[]) ticket.get("qr_token_ciphertext"), (String) ticket.get("qr_key_version"), (String) ticket.get("qr_token_hash"));
        assertNotNull(token);
        assertFalse(output.getAll().contains(token));
        assertFalse(output.getAll().contains("fixture-secret"));
    }
    @Test void concurrentSuccessCommitsOneTicketAndRecoverableEncryptedQr()throws Exception{
        UUID booking=hold();var a=payments.start(actor,booking,UUID.randomUUID(),"FAKE");outcomes.put(a.id(),evidence(a,"SUCCESS"));
        var barrier=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){
            var x=pool.submit(()->{barrier.await();payments.reconcile(a.id());return true;});
            var y=pool.submit(()->{barrier.await();payments.reconcile(a.id());return true;});
            assertTrue(x.get(20,TimeUnit.SECONDS));assertTrue(y.get(20,TimeUnit.SECONDS));
        }
        assertEquals("CONFIRMED",holds.read(actor,booking).hold().status());
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where state='BOOKED'",Integer.class));
        assertFalse(operations.get(a.id()).active());assertEquals("SUCCESS",operations.get(a.id()).status());
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.financial_events",Integer.class));
        var ticket=jdbc.queryForMap("select * from movie_app.tickets where booking_id=?",booking);
        String token=qr.recover((byte[])ticket.get("qr_token_ciphertext"),(String)ticket.get("qr_key_version"),(String)ticket.get("qr_token_hash"));
        assertNotNull(token);assertTrue(token.length()>=43);assertEquals(0,ticket.get("admitted_count"));
        var details=JSON.readTree(ticket.get("ticket_details_snapshot").toString());
        assertEquals("G6 film",details.path("movie").asText());assertEquals("G6 cinema",details.path("cinema").asText());
        assertEquals(2,details.path("seats").size());assertEquals(250000,details.path("price").asInt());assertEquals("buyer",ticket.get("customer_name_snapshot"));
        payments.reconcile(a.id());assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.tickets",Integer.class));
    }
    @Test void ticketFailureRollsBackCaptureBookingSeatsAndFact(){
        UUID booking=hold();var a=payments.start(actor,booking,UUID.randomUUID(),"FAKE");outcomes.put(a.id(),evidence(a,"SUCCESS"));
        jdbc.execute("create function movie_app.g6_reject_ticket() returns trigger language plpgsql as $$ begin raise exception 'injected issuance failure'; end $$");
        jdbc.execute("create trigger g6_reject_ticket before insert on movie_app.tickets for each row execute function movie_app.g6_reject_ticket()");
        try{
            assertThrows(org.springframework.dao.DataAccessException.class,()->payments.reconcile(a.id()));
            assertEquals("HELD",holds.read(actor,booking).hold().status());assertEquals("PENDING",operations.get(a.id()).status());
            assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.financial_events",Integer.class));
            assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.payment_events",Integer.class));
        }finally{jdbc.execute("drop trigger g6_reject_ticket on movie_app.tickets");jdbc.execute("drop function movie_app.g6_reject_ticket()");}
        payments.reconcile(a.id());assertEquals("CONFIRMED",holds.read(actor,booking).hold().status());assertEquals(1,creates.get());
    }

    @Test void missingQrKeyRejectsWebhookSettlementAndRetryIssuesOneTicket() throws Exception {
        UUID booking = hold();
        var attempt = payments.start(actor, booking, UUID.randomUUID(), "FAKE");
        outcomes.put(attempt.id(), evidence(attempt, "SUCCESS"));
        var webhook = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
            .post("/api/v1/payments/webhooks/fake").header("Authorization", "Bearer fixture-secret")
            .contentType("application/json").content("{\"attemptId\":\"" + attempt.id() + "\"}");
        String bookingPath = "/api/v1/bookings/" + booking;
        var refresh = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
            .post(bookingPath + "/payment-attempts/refresh").with(principal(actor))
            .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf());
        var end = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
            .post(bookingPath + "/end").with(principal(actor))
            .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf());
        age(booking);
        Object configuredKeys = getField(qr, "keys");
        setField(qr, "keys", "{}");
        try {
            var failure = assertThrows(jakarta.servlet.ServletException.class, () -> mvc.perform(webhook));
            assertEquals("Ticket issuance key unavailable", failure.getCause().getMessage());
            mvc.perform(refresh).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isServiceUnavailable())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value("PAYMENT_RECONCILIATION_PENDING"));
            mvc.perform(end).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict());
            assertEquals("PENDING", operations.get(attempt.id()).status());
            assertEquals("HELD", holds.read(actor, booking).hold().status());
            assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.payment_events", Integer.class));
            assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.financial_events", Integer.class));
            assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.tickets", Integer.class));
        } finally {
            setField(qr, "keys", configuredKeys);
        }

        for (int retry = 0; retry < 2; retry++) {
            mvc.perform(webhook).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
        }
        assertEquals("SUCCESS", operations.get(attempt.id()).status());
        assertEquals("CONFIRMED", holds.read(actor, booking).hold().status());
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.financial_events", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.tickets", Integer.class));
        assertEquals(1, creates.get());
        mvc.perform(refresh).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
    }
    void age(UUID booking){
        new org.springframework.transaction.support.TransactionTemplate(manager).executeWithoutResult(s->{
            jdbc.execute("alter table movie_app.bookings disable trigger guard_booking_changes");
            jdbc.update("update movie_app.bookings set hold_started_at=hold_started_at-interval '1 day',hold_expires_at=hold_expires_at-interval '1 day' where id=?",booking);
            jdbc.update("update movie_app.showtime_seats set hold_expires_at=hold_expires_at-interval '1 day' where booking_id=?",booking);
            jdbc.execute("set constraints all immediate");jdbc.execute("set constraints all deferred");
            jdbc.execute("alter table movie_app.bookings enable trigger guard_booking_changes");
        });
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"FAILED","CANCELLED","UNKNOWN","PENDING"})
    void allNonSuccessOutcomesRespectDeadlineAndNeverRefund(String status){
        UUID booking=hold();var a=payments.start(actor,booking,UUID.randomUUID(),"FAKE");outcomes.put(a.id(),evidence(a,status));
        payments.reconcile(a.id());assertEquals(status,operations.get(a.id()).status());
        assertEquals(status.equals("CANCELLED")?"CANCELLED":"HELD",holds.read(actor,booking).hold().status());
        if(!status.equals("CANCELLED")){
            age(booking);payments.reconcile(a.id());
            if(status.equals("UNKNOWN"))assertEquals("HELD",holds.read(actor,booking).hold().status());
            else if(status.equals("PENDING"))assertEquals("CANCELLED",holds.read(actor,booking).hold().status());
            else {assertTrue(expiration.expire(booking));assertEquals("EXPIRED",holds.read(actor,booking).hold().status());}
        }
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.tickets",Integer.class));
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.payment_reversals",Integer.class));
    }
    PaymentOperations.Attempt releasedAttempt(){
        UUID booking=hold();var a=payments.start(actor,booking,UUID.randomUUID(),"FAKE");age(booking);payments.reconcile(a.id());
        assertEquals("CANCELLED",holds.read(actor,booking).hold().status());return a;
    }
    @Test void lateSuccessReacquiresAllAvailableSeats(){
        var a=releasedAttempt();outcomes.put(a.id(),evidence(a,"SUCCESS"));payments.reconcile(a.id());
        assertEquals("CONFIRMED",holds.read(actor,a.bookingId()).hold().status());assertEquals(0,refunds.get());
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where state='BOOKED'",Integer.class));
    }
    @Test void lateSuccessNeverStealsAnotherHoldAndUnknownReversalQueriesSameOperation(){
        var a=releasedAttempt();UUID other=customer("other-buyer");
        var second=holds.confirm(other,UUID.randomUUID(),new SeatHolds.Selection(showtime,List.of(seats.getFirst())));
        loseRefundResponse=true;outcomes.put(a.id(),evidence(a,"SUCCESS"));payments.reconcile(a.id());
        assertEquals("REVERSAL_PENDING",holds.read(actor,a.bookingId()).hold().status());assertEquals(1,refunds.get());
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.tickets",Integer.class));
        var before=operations.reversal(a.id()).orElseThrow();assertEquals("UNKNOWN",before.status());
        payments.reconcile(a.id());payments.reconcile(a.id());
        assertEquals(1,refunds.get());assertEquals(before.key(),operations.reversal(a.id()).orElseThrow().key());
        assertEquals("REVERSED",holds.read(actor,a.bookingId()).hold().status());
        assertEquals(second.id(),jdbc.queryForObject("select booking_id from movie_app.showtime_seats where seat_id=? and showtime_id=?",UUID.class,seats.getFirst(),showtime));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.financial_events",Integer.class));
    }
    @Test void lateSuccessCannotReplaceAmendedCapturedScreening(){
        var a=releasedAttempt();jdbc.update("update movie_app.showtimes set starts_at=starts_at+interval '1 hour',ends_at=ends_at+interval '1 hour' where id=?",showtime);
        outcomes.put(a.id(),evidence(a,"SUCCESS"));payments.reconcile(a.id());
        assertEquals("REVERSED",holds.read(actor,a.bookingId()).hold().status());assertEquals(1,refunds.get());
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.tickets",Integer.class));
    }
    @Test void lateSuccessNeverStealsBookedSeatsOrDuplicatesAnotherTicket(){
        var a=releasedAttempt();UUID other=customer("paid-other");var second=holds.confirm(other,UUID.randomUUID(),new SeatHolds.Selection(showtime,seats));
        var paid=payments.start(other,second.id(),UUID.randomUUID(),"FAKE");outcomes.put(paid.id(),evidence(paid,"SUCCESS"));payments.reconcile(paid.id());
        outcomes.put(a.id(),evidence(a,"SUCCESS"));payments.reconcile(a.id());payments.reconcile(a.id());
        assertEquals("REVERSED",holds.read(actor,a.bookingId()).hold().status());assertEquals(1,refunds.get());
        assertEquals(second.id(),jdbc.queryForObject("select booking_id from movie_app.tickets",UUID.class));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where state='BOOKED' and booking_id=?",Integer.class,second.id()));
    }
    @Test void completeForeignCurrencyReversalKeepsOriginalVndDespiteRounding(){
        UUID booking=hold();var tx=new org.springframework.transaction.support.TransactionTemplate(manager);
        tx.executeWithoutResult(s->{
            var h=purchaseContract.lock(booking);var quote=new PaymentProvider.Quote("PAYPAL","SANDBOX","CARD",new java.math.BigDecimal("9.99"),"USD",new java.math.BigDecimal("0.00003997"),"fixture",java.time.Instant.now());
            var a=operations.create(booking,UUID.randomUUID(),new java.math.BigDecimal(h.total()),"VND",quote);
            operations.checkout(a.id(),new PaymentProvider.Checkout("sandbox-order",null,null));a=operations.get(a.id());
            var e=new PaymentProvider.Evidence("fx-capture",a.id(),booking,"sandbox-order","fx-capture",quote.amount(),"USD","SANDBOX","SUCCESS",java.time.Instant.now());
            var verified=operations.record(a,e,"RECONCILIATION");UUID cinema=jdbc.queryForObject("select cinema_id from movie_app.halls limit 1",UUID.class);
            operations.captured(a,verified,cinema);purchaseContract.resolution(h,"REVERSAL_PENDING");operations.requireReversal(a);
            operations.reversalResult(a,operations.reversal(a.id()).orElseThrow(),new PaymentProvider.Reversal("SUCCESS","fx-refund",java.time.Instant.now()),cinema);
            purchaseContract.resolution(h,"REVERSED");
        });
        assertEquals(new java.math.BigDecimal("0.00"),jdbc.queryForObject("select sum(case when kind='COLLECTION' then amount_vnd else -amount_vnd end) from movie_app.financial_events",java.math.BigDecimal.class));
    }
    @Autowired BookingPurchases purchaseContract;
    @Test void uncertainQueryAfterReleasedPendingTimeoutNeverReactivatesExpiredAttempt(){
        UUID booking=hold();var a=payments.start(actor,booking,UUID.randomUUID(),"FAKE");age(booking);
        new org.springframework.transaction.support.TransactionTemplate(manager).executeWithoutResult(s->{
            var h=purchaseContract.lock(booking);operations.outcome(operations.get(a.id()),"PENDING",true);purchaseContract.end(h,"EXPIRED");
        });
        outcomes.put(a.id(),evidence(a,"UNKNOWN"));payments.reconcile(a.id());
        assertEquals("UNKNOWN",operations.get(a.id()).status());assertFalse(operations.get(a.id()).active());
        assertEquals("EXPIRED",holds.read(actor,booking).hold().status());
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.tickets",Integer.class));
    }
    @Test void expiryAndSuccessRaceHasOneConsistentPurchase()throws Exception{
        UUID booking=hold();var a=payments.start(actor,booking,UUID.randomUUID(),"FAKE");age(booking);outcomes.put(a.id(),evidence(a,"SUCCESS"));
        var barrier=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){
            var x=pool.submit(()->{barrier.await();return expiration.expire(booking);});
            var y=pool.submit(()->{barrier.await();payments.reconcile(a.id());return true;});
            assertFalse(x.get(20,TimeUnit.SECONDS));assertTrue(y.get(20,TimeUnit.SECONDS));
        }
        assertEquals("CONFIRMED",holds.read(actor,booking).hold().status());assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.tickets",Integer.class));
    }
    org.springframework.test.web.servlet.request.RequestPostProcessor principal(UUID id){
        return principal(id, "CUSTOMER");
    }
    org.springframework.test.web.servlet.request.RequestPostProcessor principal(UUID id, String role){
        var version=jdbc.queryForObject("select updated_at from movie_app.users where id=?",java.sql.Timestamp.class,id).toInstant();
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(
            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                new com.se113.movie_ticket_ms.modules.identity.application.AccountIdentity.SessionUser(id,version),null,
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role))));
    }
    @Test void issuedQrSupportsScopedPreviewAndConcurrentGroupAdmission() throws Exception {
        UUID booking = hold();
        var attempt = payments.start(actor, booking, UUID.randomUUID(), "FAKE");
        outcomes.put(attempt.id(), evidence(attempt, "SUCCESS"));
        payments.reconcile(attempt.id());
        var customerTickets = mvc.perform(get("/api/v1/tickets/mine").with(principal(actor)))
            .andExpect(status().isOk()).andReturn();
        var ticket = JSON.readTree(customerTickets.getResponse().getContentAsString()).path("tickets").get(0);
        assertEquals(booking.toString(), ticket.path("bookingId").asText());
        String code = ticket.path("qrToken").asText();
        assertEquals(43, code.length());
        var other = mvc.perform(get("/api/v1/tickets/mine").with(principal(customer("different-owner"))))
            .andExpect(status().isOk()).andReturn();
        assertTrue(JSON.readTree(other.getResponse().getContentAsString()).path("tickets").isEmpty());

        UUID staff = actor("check-in-staff", "CINEMA_STAFF");
        UUID secondStaff = actor("check-in-second", "CINEMA_STAFF");
        UUID admin = actor("check-in-admin", "ADMIN");
        String previewPath = "/api/v1/staff/check-ins/preview";
        String scan = JSON.writeValueAsString(Map.of("qrToken", code, "showtimeId", showtime));
        for (var principal : List.of(principal(actor), principal(admin, "ADMIN"), principal(staff, "CINEMA_STAFF"))) {
            mvc.perform(post(previewPath).with(principal).with(csrf()).contentType("application/json").content(scan))
                .andExpect(status().isForbidden());
        }
        jdbc.update("insert into movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by) values(?,?,?),(?,?,?)",
            staff, cinema, admin, secondStaff, cinema, admin);
        mvc.perform(post(previewPath).with(principal(staff, "CINEMA_STAFF")).contentType("application/json").content(scan))
            .andExpect(status().isForbidden());
        var early = mvc.perform(post(previewPath).with(principal(staff, "CINEMA_STAFF")).with(csrf())
            .contentType("application/json").content(scan)).andExpect(status().isOk()).andReturn();
        assertEquals("CHECK_IN_TOO_EARLY", JSON.readTree(early.getResponse().getContentAsString()).path("result").asText());
        jdbc.update("update movie_app.cinemas set check_in_opens_before_minutes=1441 where id=?", cinema);
        var dashboard = mvc.perform(get("/api/v1/staff/showtimes").with(principal(staff, "CINEMA_STAFF")))
            .andExpect(status().isOk()).andReturn();
        assertEquals(showtime.toString(), JSON.readTree(dashboard.getResponse().getContentAsString()).path("showtimes").get(0).path("id").asText());
        var preview = mvc.perform(post(previewPath).with(principal(staff, "CINEMA_STAFF")).with(csrf())
            .contentType("application/json").content(scan)).andExpect(status().isOk()).andReturn();
        assertEquals("VALID", JSON.readTree(preview.getResponse().getContentAsString()).path("result").asText());
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.ticket_validation_logs", Integer.class));

        var firstKey = UUID.randomUUID();
        var first = enter(staff, code, firstKey, 1);
        assertEquals("ACCEPTED", first.path("result").asText());
        assertEquals(1, first.path("remainingAdmissions").asInt());
        var gate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var left = pool.submit(() -> { gate.await(); return enter(staff, code, UUID.randomUUID(), 1); });
            var right = pool.submit(() -> { gate.await(); return enter(secondStaff, code, UUID.randomUUID(), 1); });
            assertEquals(Set.of("ACCEPTED", "FULLY_USED"),
                Set.of(left.get(20, TimeUnit.SECONDS).path("result").asText(), right.get(20, TimeUnit.SECONDS).path("result").asText()));
        }
        assertEquals(first, enter(staff, code, firstKey, 1));
        mvc.perform(post("/api/v1/staff/check-ins").with(principal(staff, "CINEMA_STAFF")).with(csrf())
            .header("Idempotency-Key", firstKey).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("qrToken", code, "showtimeId", showtime, "count", 2))))
            .andExpect(status().isConflict());
        assertEquals(2, jdbc.queryForObject("select count(*) from movie_app.ticket_validation_logs where result='ACCEPTED'", Integer.class));
        assertEquals(2, jdbc.queryForObject("select count(*) from movie_app.showtime_seats where booking_id=? and state='BOOKED'", Integer.class, booking));
    }

    @Test void counterCashPrintAndWholeGroupRemainScopedAfterReassignment() throws Exception {
        UUID admin = actor("counter-admin", "ADMIN");
        UUID staff = actor("counter-staff", "CINEMA_STAFF");
        var staffPrincipal = principal(staff, "CINEMA_STAFF");
        var adminPrincipal = principal(admin, "ADMIN");
        var create = post("/api/v1/staff/bookings").with(csrf()).header("Idempotency-Key", UUID.randomUUID())
            .contentType("application/json").content(counterInput("CASH", seats));
        mvc.perform(create.with(staffPrincipal)).andExpect(status().isForbidden());
        mvc.perform(create.with(principal(actor))).andExpect(status().isForbidden());
        mvc.perform(create.with(adminPrincipal)).andExpect(status().isForbidden());

        String assignment = "/api/v1/admin/staff/" + staff + "/cinema";
        var record = mvc.perform(put(assignment).with(adminPrincipal).with(csrf())
            .contentType("application/json").content(JSON.writeValueAsString(Map.of("cinemaId",cinema,"expectedVersion",0))))
            .andExpect(status().isOk()).andReturn();
        long version = body(record).path("version").asLong();
        assertTrue(version > 0);
        mvc.perform(create.with(staffPrincipal)).andExpect(status().isConflict()); // Before opening.
        jdbc.update("update movie_app.showtimes set starts_at=statement_timestamp()-interval '5 minutes', ends_at=statement_timestamp()+interval '115 minutes' where id=?", showtime);

        UUID key = UUID.randomUUID();
        var sale = counterHold(staff, "CASH", key);
        UUID id = UUID.fromString(sale.path("hold").path("id").asText());
        assertEquals(sale.path("hold"), counterHold(staff, "CASH", key).path("hold"));
        assertEquals("250000.00", sale.path("hold").path("total").asText());
        assertEquals(cinema, jdbc.queryForObject("select counter_cinema_id from movie_app.bookings where id=?", UUID.class, id));
        assertNull(jdbc.queryForObject("select customer_id from movie_app.bookings where id=?", UUID.class, id));

        String path = "/api/v1/staff/bookings/" + id;
        var unpaidDiagnostic = body(mvc.perform(get(path + "/purchase-status").with(staffPrincipal))
            .andExpect(status().isOk()).andReturn());
        assertFalse(unpaidDiagnostic.path("collectionRecorded").asBoolean());
        assertFalse(unpaidDiagnostic.path("ticketIssued").asBoolean());
        mvc.perform(get(path + "/purchase-status").with(principal(actor))).andExpect(status().isForbidden());
        mvc.perform(get(path + "/ticket").with(staffPrincipal)).andExpect(status().isNotFound());
        mvc.perform(post(path + "/admission").with(staffPrincipal).with(csrf()).header("Idempotency-Key",UUID.randomUUID()))
            .andExpect(status().isNotFound());
        mvc.perform(post(path + "/cash-receipt").with(staffPrincipal).header("Idempotency-Key",UUID.randomUUID()))
            .andExpect(status().isForbidden());
        var cashKey = UUID.randomUUID();
        var first = mvc.perform(post(path + "/cash-receipt").with(staffPrincipal).with(csrf()).header("Idempotency-Key",cashKey))
            .andExpect(status().isOk()).andReturn();
        var repeat = mvc.perform(post(path + "/cash-receipt").with(staffPrincipal).with(csrf()).header("Idempotency-Key",cashKey))
            .andExpect(status().isOk()).andReturn();
        assertEquals(body(first),body(repeat));
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.cash_receipts",Integer.class));
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.financial_events where payment_method='CASH' and environment='TEST'",Integer.class));
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.payment_attempts",Integer.class));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.showtime_seats where booking_id=? and state='BOOKED'",Integer.class,id));

        var diagnosticResponse = mvc.perform(get(path + "/purchase-status").with(staffPrincipal))
            .andExpect(status().isOk()).andReturn();
        assertEquals("no-store", diagnosticResponse.getResponse().getHeader("Cache-Control"));
        var diagnostic = body(diagnosticResponse);
        assertEquals(JSON.valueToTree(Map.of("bookingId", id, "bookingStatus", "CONFIRMED",
            "collectionRecorded", true, "ticketIssued", true)), diagnostic);
        var ticket = body(mvc.perform(get(path + "/ticket").with(staffPrincipal)).andExpect(status().isOk()).andReturn());
        var reprint = body(mvc.perform(get(path + "/ticket").with(staffPrincipal)).andExpect(status().isOk()).andReturn());
        assertEquals(ticket,reprint);
        assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.transaction_access_audit where booking_id=?",Integer.class,id));
        mvc.perform(post(path + "/ticket").with(staffPrincipal)).andExpect(status().isForbidden());
        var exported = body(mvc.perform(post(path + "/ticket").with(staffPrincipal).with(csrf())).andExpect(status().isOk()).andReturn());
        assertEquals(ticket, exported);
        assertEquals(1,jdbc.queryForObject("""
            select count(*) from movie_app.transaction_access_audit where booking_id=? and actor_id=? and purpose='DETAIL_EXPORT'
            """,Integer.class,id,staff));
        assertEquals(43,ticket.path("qrToken").asText().length());
        assertEquals("counter@example.test",ticket.path("details").path("buyer_contact").asText());
        assertEquals(0,ticket.path("admittedCount").asInt());
        mvc.perform(get(path + "/ticket").with(principal(actor))).andExpect(status().isForbidden());
        var admissionKey = UUID.randomUUID();
        var receipt = body(mvc.perform(post(path + "/admission").with(staffPrincipal).with(csrf()).header("Idempotency-Key",admissionKey))
            .andExpect(status().isOk()).andReturn());
        assertEquals("ACCEPTED",receipt.path("result").asText());
        assertEquals(2,receipt.path("admittedCount").asInt());
        assertEquals(receipt,body(mvc.perform(post(path + "/admission").with(staffPrincipal).with(csrf())
            .header("Idempotency-Key",admissionKey)).andExpect(status().isOk()).andReturn()));
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.ticket_validation_logs",Integer.class));

        UUID otherCinema = jdbc.queryForObject("""
            insert into movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes)
            select location_id,'Other cinema','Test',30,15 from movie_app.cinemas where id=? returning id
            """,UUID.class,cinema);
        String reassign = JSON.writeValueAsString(Map.of("cinemaId",otherCinema,"expectedVersion",version));
        mvc.perform(put(assignment).with(adminPrincipal).with(csrf()).contentType("application/json").content(reassign)).andExpect(status().isOk());
        mvc.perform(put(assignment).with(adminPrincipal).with(csrf()).contentType("application/json").content(reassign)).andExpect(status().isConflict());
        mvc.perform(get(path + "/ticket").with(staffPrincipal)).andExpect(status().isNotFound());
        mvc.perform(get(path + "/purchase-status").with(staffPrincipal)).andExpect(status().isNotFound());
        assertEquals(cinema,jdbc.queryForObject("select counter_cinema_id from movie_app.bookings where id=?",UUID.class,id));
        assertEquals(2,jdbc.queryForObject("select count(*) from movie_app.staff_cinema_assignment_audit where staff_id=?",Integer.class,staff));
    }

    @Test void counterTransferWaitsForVerifiedEvidenceAndRacesOnlineForSameSeats() throws Exception {
        UUID staff = actor("transfer-staff", "CINEMA_STAFF");
        UUID admin = actor("transfer-admin", "ADMIN");
        jdbc.update("insert into movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by) values(?,?,?)",staff,cinema,admin);
        jdbc.update("update movie_app.cinemas set check_in_opens_before_minutes=1441 where id=?",cinema);
        var gate = new CyclicBarrier(2);
        String counterPath = "/api/v1/staff/bookings";
        try (var pool = Executors.newFixedThreadPool(2)) {
            var online = pool.submit(() -> {
                gate.await();
                try { return hold(); } catch (SeatHolds.Conflict unavailable) { return null; }
            });
            var counter = pool.submit(() -> {
                gate.await();
                return mvc.perform(post(counterPath).with(principal(staff,"CINEMA_STAFF")).with(csrf())
                    .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content(counterInput("BANK_TRANSFER",seats)))
                    .andReturn();
            });
            UUID onlineId = online.get(20,TimeUnit.SECONDS);
            var response = counter.get(20,TimeUnit.SECONDS);
            assertEquals(onlineId == null ? 200 : 409,response.getResponse().getStatus());
            assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.bookings where status='HELD'",Integer.class));
            if (onlineId != null) expiration.end(actor,onlineId);
            else mvc.perform(post(counterPath + "/" + body(response).path("hold").path("id").asText() + "/end")
                .with(principal(staff,"CINEMA_STAFF")).with(csrf())).andExpect(status().isOk());
        }
        UUID id = UUID.fromString(counterHold(staff,"BANK_TRANSFER",UUID.randomUUID()).path("hold").path("id").asText());
        String booking = counterPath + "/" + id;
        var member = principal(staff,"CINEMA_STAFF");
        mvc.perform(post(booking + "/cash-receipt").with(member).with(csrf()).header("Idempotency-Key",UUID.randomUUID()))
            .andExpect(status().isConflict());
        var started = body(mvc.perform(post(booking + "/payment-attempts").with(member).with(csrf())
            .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content("{\"success\":true}"))
            .andExpect(status().isOk()).andReturn());
        UUID attempt = UUID.fromString(started.path("id").asText());
        mvc.perform(post(booking + "/payment-attempts/refresh").with(member).with(csrf())).andExpect(status().isOk());
        assertEquals("HELD",jdbc.queryForObject("select status from movie_app.bookings where id=?",String.class,id));
        mvc.perform(get(booking + "/ticket").with(member)).andExpect(status().isNotFound());
        outcomes.put(attempt,evidence(operations.get(attempt),"SUCCESS"));
        mvc.perform(post(booking + "/payment-attempts/refresh").with(member).with(csrf())).andExpect(status().isOk());
        mvc.perform(get(booking + "/ticket").with(member)).andExpect(status().isOk());
        assertEquals("CONFIRMED",jdbc.queryForObject("select status from movie_app.bookings where id=?",String.class,id));
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.financial_events where booking_id=?",Integer.class,id));
    }

    private tools.jackson.databind.JsonNode counterHold(UUID staff, String method, UUID key) throws Exception {
        return body(mvc.perform(post("/api/v1/staff/bookings").with(principal(staff,"CINEMA_STAFF")).with(csrf())
            .header("Idempotency-Key",key).contentType("application/json").content(counterInput(method,seats)))
            .andExpect(status().isOk()).andReturn());
    }

    private String counterInput(String method, List<UUID> selected) {
        return JSON.writeValueAsString(Map.of("showtimeId",showtime,"seatIds",selected,"method",method,
            "buyer",Map.of("name","Walk-in Buyer","contact","counter@example.test")));
    }

    private tools.jackson.databind.JsonNode body(org.springframework.test.web.servlet.MvcResult result) {
        try { return JSON.readTree(result.getResponse().getContentAsString()); }
        catch (java.io.UnsupportedEncodingException failure) { throw new IllegalStateException(failure); }
    }

    @Test void manualRefundRetriesFailedLocalCommitWithoutCallingProvider() throws Exception {
        UUID booking = paidOnline();
        UUID admin = actor("refund-admin","ADMIN");
        UUID staff = actor("refund-staff","CINEMA_STAFF");
        jdbc.update("insert into movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by) values(?,?,?)",staff,cinema,admin);
        jdbc.update("update movie_app.cinemas set check_in_opens_before_minutes=1441 where id=?",cinema);
        var options = body(mvc.perform(get("/api/v1/bookings/" + booking + "/refund-options").with(principal(actor)))
            .andExpect(status().isOk()).andReturn());
        assertEquals(2,options.path("seats").size());
        UUID key = UUID.randomUUID();
        var request = refund(booking,key,List.of(seats.getFirst()));
        assertEquals("PENDING_REVIEW",request.path("status").asText());
        assertEquals(125000,request.path("amount").asInt());
        assertEquals(request,refund(booking,key,List.of(seats.getFirst())));
        mvc.perform(post("/api/v1/bookings/"+booking+"/refund-requests").with(principal(customer("other-refund"))).with(csrf())
            .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("seatIds",seats,"reason","Not my purchase")))).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/bookings/"+booking+"/refund-requests").with(principal(actor)).with(csrf())
            .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("seatIds",seats,"reason","Cannot claim the same seat twice")))).andExpect(status().isConflict());
        var second = refund(booking,UUID.randomUUID(),List.of(seats.getLast()));
        assertEquals("REJECTED",review(admin,second,"REJECT",UUID.randomUUID()).path("status").asText());
        var reviewKey=UUID.randomUUID();
        var approved=review(admin,request,"APPROVE",reviewKey);
        assertEquals("APPROVED",approved.path("status").asText());
        assertEquals(approved,review(admin,request,"APPROVE",reviewKey));
        assertEquals(0,refunds.get());

        UUID transferKey = UUID.randomUUID();
        var transferTime = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        confirmManual(actor,"CUSTOMER",approved, transferKey, transferTime).andExpect(status().isForbidden());
        String code=body(mvc.perform(get("/api/v1/tickets/mine").with(principal(actor))).andExpect(status().isOk()).andReturn())
            .path("tickets").get(0).path("qrToken").asText();
        assertEquals("ACCEPTED",enter(staff,code,UUID.randomUUID(),1).path("result").asText());
        assertEquals(request.path("id"),refund(booking,key,List.of(seats.getFirst())).path("id"));
        assertEquals("AWAITING_REFUND",jdbc.queryForObject("select rights_status from movie_app.ticket_admission_rights where booking_id=?",String.class,booking));

        jdbc.execute("""
            create function movie_app.g9_fault() returns trigger language plpgsql as $$ begin
            raise exception 'injected refund accounting failure'; end $$;
            create trigger g9_fault before insert on movie_app.financial_events for each row
            when (new.kind='REFUND') execute function movie_app.g9_fault();
            """);
        try {
            confirmManual(admin,"ADMIN",approved,transferKey,transferTime).andExpect(status().isServiceUnavailable());
            assertEquals("BOOKED",jdbc.queryForObject("select state from movie_app.showtime_seats where showtime_id=? and seat_id=?",String.class,showtime,seats.getFirst()));
        } finally {
            jdbc.execute("drop trigger g9_fault on movie_app.financial_events; drop function movie_app.g9_fault()");
        }
        var completed = body(confirmManual(admin,"ADMIN",approved,transferKey,transferTime).andExpect(status().isOk()).andReturn());
        assertEquals("COMPLETED",completed.path("status").asText());
        assertEquals(completed,body(confirmManual(admin,"ADMIN",approved,transferKey,transferTime).andExpect(status().isOk()).andReturn()));
        assertEquals(0,refunds.get());
        assertEquals("AVAILABLE",jdbc.queryForObject("select state from movie_app.showtime_seats where showtime_id=? and seat_id=?",String.class,showtime,seats.getFirst()));
        assertEquals("BOOKED",jdbc.queryForObject("select state from movie_app.showtime_seats where showtime_id=? and seat_id=?",String.class,showtime,seats.getLast()));
        assertEquals("USED",jdbc.queryForObject("select rights_status from movie_app.ticket_admission_rights where booking_id=?",String.class,booking));
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.financial_events where booking_id=? and kind='REFUND'",Integer.class,booking));
        assertEquals(admin,jdbc.queryForObject("""
            select actor_id from movie_app.refund_decision_audit where refund_request_id=? and new_status='COMPLETED'
            """,UUID.class,UUID.fromString(completed.path("id").asText())));
    }

    @Test void manualRefundCompletesTwoDisjointPartialsAfterConcurrentReview() throws Exception {
        UUID booking=paidOnline();
        UUID admin=actor("partial-admin","ADMIN");
        var failed=refund(booking,UUID.randomUUID(),List.of(seats.getFirst()));
        UUID otherAdmin=actor("partial-admin-two","ADMIN");
        var reviewGate=new CyclicBarrier(2);
        try (var pool=Executors.newFixedThreadPool(2)) {
            var first=pool.submit(()->{reviewGate.await();return reviewRace(admin,failed);});
            var next=pool.submit(()->{reviewGate.await();return reviewRace(otherAdmin,failed);});
            assertEquals(Set.of(200,409),Set.of(first.get(20,TimeUnit.SECONDS),next.get(20,TimeUnit.SECONDS)));
        }
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.refund_decision_audit where refund_request_id=? and actor_kind='ADMIN'",
            Integer.class,UUID.fromString(failed.path("id").asText())));
        var active = body(mvc.perform(get("/api/v1/admin/refund-requests").with(principal(admin,"ADMIN")))
            .andExpect(status().isOk()).andReturn()).path("items").get(0);
        var second = refund(booking,UUID.randomUUID(),List.of(seats.getLast()));
        var approvedSecond = review(admin,second,"APPROVE",UUID.randomUUID());
        for (var request : List.of(active, approvedSecond)) {
            var receipt = confirmManual(admin,"ADMIN",request, UUID.randomUUID(),
                java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MILLIS)).andExpect(status().isOk()).andReturn();
            assertEquals("COMPLETED",body(receipt).path("status").asText());
        }
        assertEquals(0,refunds.get());
        assertEquals("REFUNDED",jdbc.queryForObject("select rights_status from movie_app.ticket_admission_rights where booking_id=?",String.class,booking));
        assertEquals(0,jdbc.queryForObject("select admitted_count from movie_app.tickets where booking_id=?",Integer.class,booking));
        assertEquals(250000,jdbc.queryForObject("select sum(amount_vnd)::int from movie_app.financial_events where booking_id=? and kind='REFUND'",Integer.class,booking));
    }

    @Test void refundRequestRacesFirstAdmission() throws Exception {
        UUID booking=paidOnline();
        UUID admin=actor("race-refund-admin","ADMIN");
        UUID staff=actor("race-refund-staff","CINEMA_STAFF");
        jdbc.update("insert into movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by) values(?,?,?)",staff,cinema,admin);
        jdbc.update("update movie_app.cinemas set check_in_opens_before_minutes=1441 where id=?",cinema);
        String code=body(mvc.perform(get("/api/v1/tickets/mine").with(principal(actor))).andExpect(status().isOk()).andReturn())
            .path("tickets").get(0).path("qrToken").asText();
        var gate=new CyclicBarrier(2);
        try (var pool=Executors.newFixedThreadPool(2)) {
            var arrival=pool.submit(()->{ gate.await(); return enter(staff,code,UUID.randomUUID(),1).path("result").asText(); });
            var requested=pool.submit(()->{
                gate.await();
                return mvc.perform(post("/api/v1/bookings/"+booking+"/refund-requests").with(principal(actor)).with(csrf())
                    .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json")
                    .content(JSON.writeValueAsString(Map.of("seatIds",seats,"reason","Race fixture")))).andReturn();
            });
            var response=requested.get(20,TimeUnit.SECONDS);
            String admission=arrival.get(20,TimeUnit.SECONDS);
            if (response.getResponse().getStatus()==409) {
                assertEquals("ACCEPTED",admission);
                assertEquals(0,jdbc.queryForObject("select count(*) from movie_app.refund_requests where booking_id=?",Integer.class,booking));
            } else {
                assertEquals(201,response.getResponse().getStatus());
                assertEquals("AWAITING_REFUND",admission);
            }

        }
    }

    private int reviewRace(UUID admin, tools.jackson.databind.JsonNode request) throws Exception {
        return mvc.perform(post("/api/v1/admin/refund-requests/"+request.path("id").asText()+"/decision")
            .with(principal(admin,"ADMIN")).with(csrf()).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("decision","APPROVE","reason","Concurrent review",
                "expectedVersion",request.path("version").asLong())))).andReturn().getResponse().getStatus();
    }

    private UUID paidOnline() {
        UUID booking=hold();
        var attempt=payments.start(actor,booking,UUID.randomUUID(),"FAKE");
        outcomes.put(attempt.id(),evidence(attempt,"SUCCESS"));
        payments.reconcile(attempt.id());
        return booking;
    }

    private tools.jackson.databind.JsonNode refund(UUID booking, UUID key, List<UUID> selected) throws Exception {
        return body(mvc.perform(post("/api/v1/bookings/"+booking+"/refund-requests").with(principal(actor)).with(csrf())
            .header("Idempotency-Key",key).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("seatIds",selected,"reason","Customer refund fixture"))))
            .andExpect(status().isCreated()).andReturn());
    }

    private tools.jackson.databind.JsonNode review(UUID admin, tools.jackson.databind.JsonNode request, String decision, UUID key) throws Exception {
        return body(mvc.perform(post("/api/v1/admin/refund-requests/"+request.path("id").asText()+"/decision")
            .with(principal(admin,"ADMIN")).with(csrf()).header("Idempotency-Key",key).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("decision",decision,"reason","Admin reviewed request","expectedVersion",request.path("version").asLong()))))
            .andExpect(status().isOk()).andReturn());
    }

    private org.springframework.test.web.servlet.ResultActions confirmManual(UUID user, String role,
            tools.jackson.databind.JsonNode request, UUID key, java.time.Instant transferTime) throws Exception {
        return mvc.perform(post("/api/v1/admin/refund-requests/"+request.path("id").asText()+"/confirm-manual")
            .with(principal(user,role)).with(csrf()).header("Idempotency-Key",key).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("reference","manual-" + request.path("id").asText(),
                "occurredAt",transferTime.toString(),"expectedVersion",request.path("version").asLong()))));
    }

    private UUID actor(String name, String role) {
        return jdbc.queryForObject("""
            insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
            values(?,'synthetic-hash',?,?,'ACTIVE',now()) returning id
            """, UUID.class, name + "@example.test", name, role);
    }

    private tools.jackson.databind.JsonNode enter(UUID staff, String code, UUID key, int count) throws Exception {
        var receipt = mvc.perform(post("/api/v1/staff/check-ins").with(principal(staff, "CINEMA_STAFF")).with(csrf())
            .header("Idempotency-Key", key).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("qrToken", code, "showtimeId", showtime, "count", count))))
            .andExpect(status().isOk()).andReturn();
        return JSON.readTree(receipt.getResponse().getContentAsString());
    }

    @Test void ownedApiRequiresCustomerAndCsrf()throws Exception{
        UUID booking=hold();String path="/api/v1/bookings/"+booking+"/payment-attempts";
        var post=org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path);
        mvc.perform(post.with(principal(actor)).header("Idempotency-Key",UUID.randomUUID()).contentType("application/json").content("{\"method\":\"FAKE\"}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).with(principal(actor))
            .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
            .header("Idempotency-Key",UUID.randomUUID()).contentType("application/json")
            .content("{\"method\":\"FAKE\",\"concessionsRevision\":0,\"amount\":1,\"environment\":\"LIVE\"}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.amount").value(250000))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.environment").value("TEST"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path+"/latest").with(principal(customer("other"))))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
    }
    @Test void failedRetryUsesNewAttemptAndSameOriginalDeadline(){
        UUID booking=hold(),key=UUID.randomUUID();var first=payments.start(actor,booking,key,"FAKE");
        var original=holds.read(actor,booking).hold();
        jdbc.update("update movie_app.payment_attempts set status='FAILED',is_active=false where id=?",first.id());
        var retry=payments.start(actor,booking,UUID.randomUUID(),"FAKE");
        assertNotEquals(first.id(),retry.id());assertEquals(original,holds.read(actor,booking).hold());
        assertEquals(first.id(),payments.start(actor,booking,key,"FAKE").id());assertEquals(2,creates.get());
        assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.payment_attempts where is_active",Integer.class));
    }
    @Test void repeatedAndConcurrentPayHaveOneDurableDispatch()throws Exception{
        UUID booking=hold(),key=UUID.randomUUID();
        var barrier=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->{barrier.await();return payments.start(actor,booking,key,"FAKE");});
            var b=pool.submit(()->{barrier.await();return payments.start(actor,booking,UUID.randomUUID(),"FAKE");});
            assertEquals(a.get(20,TimeUnit.SECONDS).id(),b.get(20,TimeUnit.SECONDS).id());
        }
        assertEquals(1,creates.get());assertEquals(1,jdbc.queryForObject("select count(*) from movie_app.payment_attempts",Integer.class));
        var attempt=payments.read(actor,booking);var deadline=holds.read(actor,booking).hold().deadline();
        assertEquals(attempt.id(),payments.start(actor,booking,key,"FAKE").id());
        assertEquals(deadline,holds.read(actor,booking).hold().deadline());assertEquals(new java.math.BigDecimal("250000.00"),attempt.amount());
        assertThrows(SeatHolds.Missing.class,()->payments.start(customer("intruder"),booking,UUID.randomUUID(),"FAKE"));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("update movie_app.payment_attempts set provider_amount=1 where id=?",attempt.id()));
        assertThrows(org.springframework.dao.DataAccessException.class,()->jdbc.update("update movie_app.payment_attempts set provider_order_reference='forged' where id=?",attempt.id()));
    }
}
