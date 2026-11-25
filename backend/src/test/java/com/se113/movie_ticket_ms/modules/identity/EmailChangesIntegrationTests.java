package com.se113.movie_ticket_ms.modules.identity;

import com.se113.movie_ticket_ms.modules.identity.application.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "G2_TEST_DB_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:15432/g2_tests")
class EmailChangesIntegrationTests {
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("G2_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> "identity_tests");
        registry.add("spring.datasource.password", () -> "identity_tests_local_only");
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired IdentityService identity;
    @Autowired EmailChanges changes;
    @MockitoBean IdentityMail mail;
    final Map<String, String> codes = new ConcurrentHashMap<>();
    final JsonMapper json = JsonMapper.builder().build();
    String resetToken;

    @BeforeAll static void schema(@Autowired JdbcTemplate jdbc) throws Exception {
        assertEquals("g2_tests", jdbc.queryForObject("select current_database()", String.class));
        if (Boolean.FALSE.equals(jdbc.queryForObject("select exists(select 1 from pg_namespace where nspname='movie_app')", Boolean.class))) {
            for (String name : new String[]{"V1__movie_ticket_schema.sql", "V2__account_suspense_status.sql", "V3__versioned_settings_and_counter_sales.sql",
                    "V4__refunds_and_admission_rights.sql", "V5__reporting_and_retention_evidence.sql", "V6__finite_settings_timestamps.sql", "V7__email_change_operations.sql"})
                jdbc.execute(new ClassPathResource("db/migration/" + name).getContentAsString(StandardCharsets.UTF_8));
        }
        assertNotNull(jdbc.queryForObject("select to_regclass('movie_app.email_change_operations')", String.class));
    }
    @BeforeEach void fixtures() {
        jdbc.execute("truncate movie_app.users cascade");
        reset(mail);
        doAnswer(call -> { codes.put(call.getArgument(0), call.getArgument(1)); return null; }).when(mail).verification(anyString(), anyString());
        doAnswer(call -> { resetToken = call.getArgument(1); return null; }).when(mail).passwordReset(anyString(), anyString(), anyString());
    }
    UUID customer(String email) {
        UUID challenge = identity.register("Customer", email, "Password123");
        identity.verify(challenge, codes.get(email));
        return identity.authenticate(email, "Password123").id();
    }
    MockHttpSession login(String email) throws Exception {
        return (MockHttpSession) post("login", Map.of("email", email, "password", "Password123"), null, null).getRequest().getSession();
    }
    MvcResult post(String path, Object payload, MockHttpSession session, UUID key) throws Exception {
        var csrfRequest = get("/api/v1/identity/csrf");
        if (session != null) csrfRequest.session(session);
        var csrf = mvc.perform(csrfRequest).andReturn();
        var builder = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/identity/" + path)
            .session((MockHttpSession) csrf.getRequest().getSession()).header("X-CSRF-TOKEN", body(csrf).get("token").asText())
            .contentType("application/json").content(json.writeValueAsString(payload));
        if (key != null) builder.header("Idempotency-Key", key);
        return mvc.perform(builder).andReturn();
    }
    JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)); }
    String email(UUID actor) { return jdbc.queryForObject("select email from movie_app.users where id=?", String.class, actor); }
    void age(UUID id) { jdbc.update("update movie_app.email_verifications set created_at=clock_timestamp()-interval '61 seconds' where id=?", id); }

    @Test void httpChangeKeepsCurrentSessionRevokesOthersAndResetTokensAndPreservesGoogle() throws Exception {
        String old = "old@example.test", target = "new@example.test";
        UUID actor = customer(old);
        identity.google("stable-subject", old, "Google", true, actor);
        var current = login(old); var other = login(old);
        identity.requestPasswordReset(old);
        var requestKey = UUID.randomUUID();
        var input = Map.of("newEmail", target);
        var request = post("email-change", input, current, requestKey);
        assertEquals(201, request.getResponse().getStatus());
        assertEquals("no-store", request.getResponse().getHeader("Cache-Control"));
        assertEquals(body(request), body(post("email-change", input, current, requestKey)));
        verify(mail, times(1)).verification(eq(target), anyString());
        assertEquals(old, email(actor));
        String id = body(request).get("challengeId").asText();
        var key = UUID.randomUUID();
        var confirm = Map.of("challengeId", id, "code", codes.get(target));
        var result = post("email-change/confirm", confirm, current, key);
        assertEquals(200, result.getResponse().getStatus());
        assertEquals(actor.toString(), body(result).get("customerId").asText());
        assertEquals(target, email(actor));
        assertEquals(body(result), body(post("email-change/confirm", confirm, current, key)));
        var me = mvc.perform(get("/api/v1/identity/me").session(current)).andExpect(status().isOk()).andReturn();
        assertEquals(target, body(me).get("user").get("email").asText());
        mvc.perform(get("/api/v1/identity/me").session(other)).andExpect(status().isUnauthorized());
        assertThrows(IdentityException.class, () -> identity.resetPassword(resetToken, "NewPassword123"));
        assertThrows(IdentityException.class, () -> identity.requestPasswordReset(old));
        identity.requestPasswordReset(target);
        assertEquals(actor, identity.google("stable-subject", old, "Changed Google name", true, null).id());
        assertEquals(actor, identity.authenticate(target, "Password123").id());
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.user_identities", Integer.class));
    }

    @Test void wrongAttemptsPersistAndIdenticalRetryDoesNotSpendAnotherAttempt() {
        UUID actor = customer("old@example.test");
        var challenge = changes.request(actor, UUID.randomUUID(), "new@example.test");
        String wrong = codes.get(challenge.targetEmail()).equals("000000") ? "111111" : "000000";
        UUID key = UUID.randomUUID();
        for (int n = 0; n < 2; n++) assertThrows(IdentityException.InvalidCode.class, () -> changes.confirm(actor, key, challenge.challengeId(), wrong));
        assertEquals(1, jdbc.queryForObject("select failed_attempts from movie_app.email_verifications where id=?", Integer.class, challenge.challengeId()));
        for (int n = 1; n < 5; n++) assertThrows(IdentityException.InvalidCode.class, () -> changes.confirm(actor, UUID.randomUUID(), challenge.challengeId(), wrong));
        assertEquals(429, assertThrows(IdentityException.class, () -> changes.confirm(actor, UUID.randomUUID(), challenge.challengeId(), codes.get(challenge.targetEmail()))).status());
        assertEquals("old@example.test", email(actor));
    }

    @Test void expiredCodeRejectsWithoutReplacingEmail() {
        UUID actor = customer("old@example.test");
        var c = changes.request(actor, UUID.randomUUID(), "new@example.test");
        jdbc.update("update movie_app.email_verifications set created_at=clock_timestamp()-interval '11 minutes', expires_at=clock_timestamp()-interval '1 second' where id=?", c.challengeId());
        assertEquals("EXPIRED_VERIFICATION_CODE", assertThrows(IdentityException.class,
            () -> changes.confirm(actor, UUID.randomUUID(), c.challengeId(), codes.get(c.targetEmail()))).code());
        assertEquals("old@example.test", email(actor));
    }

    @Test void resendCooldownSupersedesOnlyAfterMailSuccessAndReplaysOnce() {
        UUID actor = customer("old@example.test");
        var c = changes.request(actor, UUID.randomUUID(), "new@example.test");
        String oldCode = codes.get(c.targetEmail());
        assertEquals(429, assertThrows(IdentityException.class, () -> changes.resend(actor, UUID.randomUUID(), c.challengeId())).status());
        age(c.challengeId());
        doThrow(new IdentityMail.DeliveryUnavailable()).when(mail).verification(eq(c.targetEmail()), anyString());
        assertThrows(IdentityMail.DeliveryUnavailable.class, () -> changes.resend(actor, UUID.randomUUID(), c.challengeId()));
        assertNull(jdbc.queryForObject("select superseded_at from movie_app.email_verifications where id=?", java.sql.Timestamp.class, c.challengeId()));
        doAnswer(call -> { codes.put(call.getArgument(0), call.getArgument(1)); return null; }).when(mail).verification(anyString(), anyString());
        var key = UUID.randomUUID();
        var next = changes.resend(actor, key, c.challengeId());
        assertEquals(next, changes.resend(actor, key, c.challengeId()));
        assertNotEquals(c.challengeId(), next.challengeId());
        assertThrows(IdentityException.class, () -> changes.confirm(actor, UUID.randomUUID(), c.challengeId(), oldCode));
        assertEquals(5, next.remainingAttempts());
        changes.confirm(actor, UUID.randomUUID(), next.challengeId(), codes.get(next.targetEmail()));
    }

    @Test void failedNewRequestLeavesPriorCodeUsable() {
        UUID actor = customer("old@example.test");
        var c = changes.request(actor, UUID.randomUUID(), "first@example.test");
        doThrow(new IdentityMail.DeliveryUnavailable()).when(mail).verification(eq("second@example.test"), anyString());
        assertThrows(IdentityMail.DeliveryUnavailable.class, () -> changes.request(actor, UUID.randomUUID(), "second@example.test"));
        changes.confirm(actor, UUID.randomUUID(), c.challengeId(), codes.get(c.targetEmail()));
        assertEquals("first@example.test", email(actor));
    }

    @Test void purposeOwnershipConsumptionAndChangedPayloadAreRejected() {
        UUID actor = customer("old@example.test"), other = customer("other@example.test");
        UUID registration = jdbc.queryForObject("select id from movie_app.email_verifications where user_id=? and purpose='REGISTRATION'", UUID.class, actor);
        assertEquals(404, assertThrows(IdentityException.class, () -> changes.confirm(actor, UUID.randomUUID(), registration, "123456")).status());
        UUID key = UUID.randomUUID();
        var c = changes.request(actor, key, "new@example.test");
        assertEquals(409, assertThrows(IdentityException.class, () -> changes.request(actor, key, "different@example.test")).status());
        assertEquals(404, assertThrows(IdentityException.class, () -> changes.confirm(other, UUID.randomUUID(), c.challengeId(), codes.get(c.targetEmail()))).status());
        changes.confirm(actor, UUID.randomUUID(), c.challengeId(), codes.get(c.targetEmail()));
        assertThrows(IdentityException.class, () -> changes.confirm(actor, UUID.randomUUID(), c.challengeId(), codes.get(c.targetEmail())));
    }

    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF", "SUSPENSE", "PENDING_VERIFICATION"})
    void ineligibleAccountsCannotIssueChange(String type) {
        UUID actor = customer("old@example.test");
        if (type.equals("ADMIN") || type.equals("CINEMA_STAFF")) jdbc.update("update movie_app.users set role=? where id=?", type, actor);
        else jdbc.update("update movie_app.users set status=? where id=?", type, actor);
        clearInvocations(mail);
        assertEquals(403, assertThrows(IdentityException.class, () -> changes.request(actor, UUID.randomUUID(), "new@example.test")).status());
        verifyNoInteractions(mail);
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.email_change_operations", Integer.class));
    }

    @Test void csrfSessionAndKeyAreRequired() throws Exception {
        UUID actor = customer("old@example.test");
        var session = login(email(actor));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/identity/email-change")
            .session(session).contentType("application/json").content("{\"newEmail\":\"new@example.test\"}"))
            .andExpect(status().isForbidden());
        assertEquals(401, post("email-change", Map.of("newEmail", "new@example.test"), null, UUID.randomUUID()).getResponse().getStatus());
        assertEquals(400, post("email-change", Map.of("newEmail", "new@example.test"), session, null).getResponse().getStatus());
    }

    @Test void twoCustomersCompetingForSameEmailHaveOneAtomicWinner() throws Exception {
        UUID a = customer("a@example.test"), b = customer("b@example.test");
        var first = changes.request(a, UUID.randomUUID(), "target@example.test");
        String firstCode = codes.get(first.targetEmail());
        var second = changes.request(b, UUID.randomUUID(), first.targetEmail());
        String secondCode = codes.get(second.targetEmail());
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> attempt(barrier, a, first.challengeId(), firstCode));
            var two = pool.submit(() -> attempt(barrier, b, second.challengeId(), secondCode));
            assertEquals(1, (one.get(15, TimeUnit.SECONDS) ? 1 : 0) + (two.get(15, TimeUnit.SECONDS) ? 1 : 0));
        }
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.users where email='target@example.test'", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.email_verifications where purpose='EMAIL_CHANGE' and consumed_at is not null", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.users where email in ('a@example.test','b@example.test')", Integer.class));
    }
    boolean attempt(CyclicBarrier barrier, UUID actor, UUID challenge, String code) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        try { changes.confirm(actor, UUID.randomUUID(), challenge, code); return true; }
        catch (IdentityException conflict) { assertEquals("EMAIL_EXISTS", conflict.code()); return false; }
    }

    @Test void databaseFailureRollsBackEmailConsumptionAndResetRevocation() {
        UUID actor = customer("old@example.test");
        identity.requestPasswordReset("old@example.test");
        var c = changes.request(actor, UUID.randomUUID(), "new@example.test");
        jdbc.execute("""
            create function movie_app.g2_fail_result() returns trigger language plpgsql as $$
            begin if NEW.operation='CONFIRM' then raise exception 'injected local failure'; end if; return NEW; end $$;
            create trigger g2_fail_result before insert on movie_app.email_change_operations for each row execute function movie_app.g2_fail_result();
            """);
        try {
            assertThrows(RuntimeException.class, () -> changes.confirm(actor, UUID.randomUUID(), c.challengeId(), codes.get(c.targetEmail())));
            assertEquals("old@example.test", email(actor));
            assertNull(jdbc.queryForObject("select consumed_at from movie_app.email_verifications where id=?", java.sql.Timestamp.class, c.challengeId()));
            assertNull(jdbc.queryForObject("select revoked_at from movie_app.password_reset_tokens where user_id=?", java.sql.Timestamp.class, actor));
        } finally {
            jdbc.execute("drop trigger g2_fail_result on movie_app.email_change_operations; drop function movie_app.g2_fail_result()");
        }
        changes.confirm(actor, UUID.randomUUID(), c.challengeId(), codes.get(c.targetEmail()));
    }

    @Test void emailChangePreservesPurchasedBookingTicketAndCapturesSessionVersionUnderLock() throws Exception {
        UUID actor = customer("old@example.test");
        jdbc.execute(new ClassPathResource("g2-purchase.sql").getContentAsString(StandardCharsets.UTF_8).formatted(actor));
        String purchaseSql = """
            select jsonb_build_object('booking',to_jsonb(b),'ticket',to_jsonb(t),
              'seats',(select jsonb_agg(to_jsonb(s)) from movie_app.booking_seats s where s.booking_id=b.id))::text
            from movie_app.bookings b join movie_app.tickets t on t.booking_id=b.id where b.customer_id=?
            """;
        String before = jdbc.queryForObject(purchaseSql, String.class, actor);
        var challenge = changes.request(actor, UUID.randomUUID(), "new@example.test");
        var completion = changes.completeForSession(actor, UUID.randomUUID(), challenge.challengeId(), codes.get(challenge.targetEmail()));
        assertEquals("new@example.test", completion.account().email());
        assertEquals(actor, completion.account().id());
        assertEquals(identity.current(actor).updatedAt(), completion.account().updatedAt());
        assertEquals(before, jdbc.queryForObject(purchaseSql, String.class, actor));
        identity.requestPasswordReset("new@example.test");
        identity.resetPassword(resetToken, "ChangedPassword123");
        assertNotEquals(identity.current(actor).updatedAt(), completion.account().updatedAt());
    }

    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void fullSchemaDeniesProvisionedRecoveryAndLegacyTokenWithoutMutatingSession(String role) throws Exception {
        UUID actor = customer("provisioned@example.test");
        identity.requestPasswordReset(email(actor));
        String legacy = resetToken;
        jdbc.update("update movie_app.users set role=? where id=?", role, actor);
        var before = identity.current(actor);
        var session = login(email(actor));
        int tokens = jdbc.queryForObject("select count(*) from movie_app.password_reset_tokens", Integer.class);
        clearInvocations(mail);
        assertEquals(200, post("password-reset", Map.of("email", email(actor)), null, null).getResponse().getStatus());
        var denied = post("password-reset/confirm", Map.of("token", legacy, "password", "ChangedPassword123"), null, null);
        assertEquals(400, denied.getResponse().getStatus());
        assertEquals("INVALID_RESET_TOKEN", body(denied).get("code").asText());
        assertEquals(tokens, jdbc.queryForObject("select count(*) from movie_app.password_reset_tokens", Integer.class));
        verifyNoInteractions(mail);
        assertEquals(before, identity.current(actor));
        mvc.perform(get("/api/v1/identity/me").session(session)).andExpect(status().isOk());
        for (String path : new String[]{"email-change", "email-change/confirm", "email-change/resend"}) {
            assertEquals(403, post(path, Map.of("newEmail", "new@example.test", "challengeId", UUID.randomUUID(), "code", "123456"), session, UUID.randomUUID()).getResponse().getStatus());
        }
        assertEquals(403, post("profile", Map.of("fullName", "Forbidden", "phone", ""), session, null).getResponse().getStatus());
    }

    @Test void replacementCustomerRecoveryRevokesPreviousTokenAndUsesExactThirtyMinutes() throws Exception {
        UUID actor = customer("customer@example.test");
        var session = login(email(actor));
        identity.requestPasswordReset(email(actor));
        String first = resetToken;
        identity.requestPasswordReset(email(actor));
        String second = resetToken;
        assertNotEquals(first, second);
        assertThrows(IdentityException.class, () -> identity.resetPassword(first, "ChangedPassword123"));
        assertEquals(2, jdbc.queryForObject("select count(*) from movie_app.password_reset_tokens where expires_at=created_at+interval '30 minutes'", Integer.class));
        identity.resetPassword(second, "ChangedPassword123");
        assertThrows(IdentityException.class, () -> identity.resetPassword(second, "AnotherPassword123"));
        assertEquals(actor, identity.authenticate(email(actor), "ChangedPassword123").id());
        assertTrue(identity.current(actor).passwordHash().startsWith("$2"));
        mvc.perform(get("/api/v1/identity/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test void concurrentResendAndConfirmLeaveOneCoherentChallengeAndEmail() throws Exception {
        UUID actor = customer("old@example.test");
        var challenge = changes.request(actor, UUID.randomUUID(), "new@example.test");
        String originalCode = codes.get(challenge.targetEmail());
        age(challenge.challengeId());
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var confirm = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                try { changes.confirm(actor, UUID.randomUUID(), challenge.challengeId(), originalCode); return true; }
                catch (IdentityException closed) { assertEquals("INVALID_VERIFICATION_CODE", closed.code()); return false; }
            });
            var resend = pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                try { return changes.resend(actor, UUID.randomUUID(), challenge.challengeId()); }
                catch (IdentityException closed) { assertEquals("INVALID_VERIFICATION_CODE", closed.code()); return null; }
            });
            boolean confirmed = confirm.get(15, TimeUnit.SECONDS);
            var replacement = resend.get(15, TimeUnit.SECONDS);
            assertEquals(confirmed, replacement == null);
            if (confirmed) assertEquals("new@example.test", email(actor));
            else {
                assertEquals("old@example.test", email(actor));
                changes.confirm(actor, UUID.randomUUID(), replacement.challengeId(), codes.get(replacement.targetEmail()));
            }
        }
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.email_verifications where purpose='EMAIL_CHANGE' and consumed_at is not null", Integer.class));
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.email_verifications where purpose='EMAIL_CHANGE' and consumed_at is null and superseded_at is null", Integer.class));
    }

    @Test void duplicateConcurrentRequestSendsOneMailAndStoresNoPlaintextCode() throws Exception {
        UUID actor = customer("old@example.test"), key = UUID.randomUUID();
        var barrier = new CyclicBarrier(2);
        clearInvocations(mail);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<EmailChanges.Challenge> action = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return changes.request(actor, key, "new@example.test");
            };
            var first = pool.submit(action); var second = pool.submit(action);
            assertEquals(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        }
        verify(mail, times(1)).verification(eq("new@example.test"), anyString());
        String evidence = jdbc.queryForObject("select token_hash from movie_app.email_verifications where user_id=? and purpose='EMAIL_CHANGE'", String.class, actor);
        String fingerprint = jdbc.queryForObject("select payload_hash from movie_app.email_change_operations where user_id=?", String.class, actor);
        assertTrue(evidence.startsWith("$2")); assertTrue(fingerprint.startsWith("$2"));
        assertNotEquals(codes.get("new@example.test"), evidence);
        String result = jdbc.queryForObject("select result::text from movie_app.email_change_operations where user_id=?", String.class, actor);
        assertFalse(result.contains("\"code\""));
    }
}
