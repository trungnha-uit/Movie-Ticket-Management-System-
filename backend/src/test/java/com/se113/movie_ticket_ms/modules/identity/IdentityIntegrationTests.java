package com.se113.movie_ticket_ms.modules.identity;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityMail;
import com.se113.movie_ticket_ms.modules.identity.application.IdentityService;
import com.se113.movie_ticket_ms.modules.identity.infrastructure.GoogleAuthorizationRequests;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:15432/identity_tests.*")
class IdentityIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired IdentityService identity;
    @MockitoBean IdentityMail mail;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final RSAKey KEY;
    private static final RSAKey WRONG_KEY;
    private static final HttpServer GOOGLE;
    private static String subject;
    private static String email;
    private static boolean verified;
    private static boolean includeVerification;
    private static String nonce;
    private static String audience;
    private static String issuer;
    private static boolean wrongSignature;
    private static String sentCode;
    private static String sentReset;

    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("test-key").generate();
            WRONG_KEY = new RSAKeyGenerator(2048).keyID("test-key").generate();
            GOOGLE = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            GOOGLE.createContext("/jwks", exchange -> {
                byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body); exchange.close();
            });
            GOOGLE.createContext("/token", exchange -> {
                try {
                    var claims = new JWTClaimsSet.Builder().issuer(issuer).subject(subject).audience(audience)
                        .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                        .claim("email", email).claim("email_verified", includeVerification ? verified : null).claim("name", "Google Customer")
                        .claim("nonce", nonce).build();
                    var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims);
                    jwt.sign(new RSASSASigner(wrongSignature ? WRONG_KEY : KEY));
                    byte[] body = JSON.writeValueAsBytes(Map.of("access_token", "test-access-token", "token_type", "Bearer",
                        "expires_in", 300, "scope", "openid profile email", "id_token", jwt.serialize()));
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } catch (Exception ex) { throw new RuntimeException(ex); }
                finally { exchange.close(); }
            });
            GOOGLE.createContext("/userinfo", exchange -> {
                byte[] body = JSON.writeValueAsBytes(Map.of("sub", subject, "email", email, "email_verified", true, "name", "Google Customer"));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body); exchange.close();
            });
            GOOGLE.start();
        } catch (Exception ex) { throw new ExceptionInInitializerError(ex); }
    }

    @DynamicPropertySource
    static void googleProperties(DynamicPropertyRegistry registry) {
        String provider = "http://127.0.0.1:" + GOOGLE.getAddress().getPort();
        registry.add("spring.security.oauth2.client.registration.google.client-id", () -> "test-client");
        registry.add("spring.security.oauth2.client.registration.google.client-secret", () -> "test-secret");
        registry.add("spring.security.oauth2.client.registration.google.scope", () -> "openid,profile,email");
        registry.add("spring.security.oauth2.client.registration.google.redirect-uri", () -> "http://localhost/login/oauth2/code/google");
        registry.add("spring.security.oauth2.client.provider.google.authorization-uri", () -> provider + "/auth");
        registry.add("spring.security.oauth2.client.provider.google.token-uri", () -> provider + "/token");
        registry.add("spring.security.oauth2.client.provider.google.jwk-set-uri", () -> provider + "/jwks");
        registry.add("spring.security.oauth2.client.provider.google.user-info-uri", () -> provider + "/userinfo");
        registry.add("identity.frontend-url", () -> "http://localhost:5173");
    }

    @BeforeAll
    static void schema(@Autowired JdbcTemplate jdbc) throws Exception {
        // The class is opt-in and can only mutate this dedicated loopback test database.
        assertEquals("identity_tests", jdbc.queryForObject("select current_database()", String.class));
        if (Boolean.FALSE.equals(jdbc.queryForObject("select exists(select 1 from pg_namespace where nspname='movie_app')", Boolean.class))) {
            String sql = new ClassPathResource("db/migration/V1__movie_ticket_schema.sql").getContentAsString(StandardCharsets.UTF_8);
            jdbc.execute(sql);
        }
        var constraint = jdbc.queryForObject("select pg_get_constraintdef(oid) from pg_constraint where conrelid = 'movie_app.users'::regclass and conname = 'users_status_check'", String.class);
        if (!constraint.contains("SUSPENSE"))
            jdbc.execute(new ClassPathResource("db/migration/V2__account_suspense_status.sql").getContentAsString(StandardCharsets.UTF_8));
        // These legacy Identity scenarios run on V1/V2; include reset revocation storage
        // used by the current repository. Full G2 migration tests use their own database.
        jdbc.execute("alter table movie_app.password_reset_tokens add column if not exists revoked_at timestamptz");
    }

    @BeforeEach
    void freshIdentity() {
        jdbc.execute("truncate movie_app.users cascade");
        subject = UUID.randomUUID().toString(); email = UUID.randomUUID() + "@example.com";
        verified = true; includeVerification = true; audience = "test-client"; issuer = "https://accounts.google.com"; wrongSignature = false;
        reset(mail);
        doAnswer(call -> { sentCode = call.getArgument(1); return null; }).when(mail).verification(anyString(), anyString());
        doAnswer(call -> { sentReset = call.getArgument(1); return null; }).when(mail).passwordReset(anyString(), anyString(), anyString());
    }

    @AfterAll static void stopGoogle() { GOOGLE.stop(0); }

    private JsonNode body(MvcResult result) throws Exception { return JSON.readTree(result.getResponse().getContentAsString()); }

    private record Csrf(MockHttpSession session, String value) {}
    private Csrf csrf(MockHttpSession session) throws Exception {
        var request = get("/api/v1/identity/csrf");
        if (session != null) request.session(session);
        var result = mvc.perform(request).andExpect(status().isOk()).andReturn();
        return new Csrf((MockHttpSession) result.getRequest().getSession(), body(result).get("token").asText());
    }

    private MvcResult postJson(String path, Object payload, MockHttpSession session) throws Exception {
        var csrf = csrf(session);
        return mvc.perform(post("/api/v1/identity/" + path).session(csrf.session())
            .header("X-CSRF-TOKEN", csrf.value()).contentType("application/json").content(JSON.writeValueAsString(payload))).andReturn();
    }

    private UUID register() { return identity.register("Customer", email, "Password123"); }
    private MockHttpSession passwordSession() throws Exception {
        var id = register(); identity.verify(id, sentCode);
        var login = postJson("login", Map.of("email", email, "password", "Password123", "rememberMe", true), null);
        assertEquals(200, login.getResponse().getStatus());
        return (MockHttpSession) login.getRequest().getSession();
    }

    @Test void adminMovieCreationPersistsGenresAndRejectsDuplicateOrInvalidRequests() throws Exception {
        var customerSession = passwordSession();
        String slug = "test-movie-" + UUID.randomUUID(), genre = "Drama " + UUID.randomUUID();
        var payload = Map.of("title", "Test movie", "slug", slug, "description", "A new film.", "durationMinutes", 125,
            "ageRating", "T13", "posterUrl", "https://cinema.example.test/poster.jpg", "releaseDate", "2026-10-24", "genres", List.of(genre, genre));
        try {
            var token = csrf(customerSession);
            mvc.perform(post("/api/v1/admin/movies").session(token.session()).header("X-CSRF-TOKEN", token.value())
                .contentType("application/json").content(JSON.writeValueAsString(payload))).andExpect(status().isForbidden());
            assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.movies where slug = ?", Integer.class, slug));
            jdbc.update("update movie_app.users set role = 'ADMIN' where email = ?", email);
            var login = postJson("login", Map.of("email", email, "password", "Password123", "rememberMe", false), null);
            var session = (MockHttpSession) login.getRequest().getSession();
            token = csrf(session);
            mvc.perform(post("/api/v1/admin/movies").session(token.session()).header("X-CSRF-TOKEN", token.value())
                .contentType("application/json").content(JSON.writeValueAsString(payload))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE")).andExpect(jsonPath("$.durationMinutes").value(125))
                .andExpect(jsonPath("$.releaseDate").value("2026-10-24")).andExpect(jsonPath("$.genres.length()").value(1));
            mvc.perform(get("/api/v1/admin/movies").session(session).param("q", slug)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].slug").value(slug));
            mvc.perform(post("/api/v1/admin/movies").session(token.session()).header("X-CSRF-TOKEN", token.value())
                .contentType("application/json").content(JSON.writeValueAsString(payload))).andExpect(status().isConflict());
            assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.movies where slug = ?", Integer.class, slug));
            var second = new java.util.HashMap<String, Object>(payload); second.put("slug", slug + "-second");
            mvc.perform(post("/api/v1/admin/movies").session(token.session()).header("X-CSRF-TOKEN", token.value())
                .contentType("application/json").content(JSON.writeValueAsString(second))).andExpect(status().isCreated());
            assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.genres where name = ?", Integer.class, genre));
            second.put("slug", slug + "-invalid"); second.put("durationMinutes", 1.5);
            mvc.perform(post("/api/v1/admin/movies").session(token.session()).header("X-CSRF-TOKEN", token.value())
                .contentType("application/json").content(JSON.writeValueAsString(second))).andExpect(status().isBadRequest());
            assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.movies where slug = ?", Integer.class, slug + "-invalid"));
        } finally {
            jdbc.update("delete from movie_app.movie_genres where movie_id in (select id from movie_app.movies where slug like ?)", slug + "%");
            jdbc.update("delete from movie_app.movies where slug like ?", slug + "%");
            jdbc.update("delete from movie_app.genres where name = ?", genre);
        }
    }

    @Test void adminSuspensionPersistsAndBlocksPasswordGoogleAndOldSessionsUntilFreshSignIn() throws Exception {
        var customerSession = passwordSession();
        var customer = identity.authenticate(email, "Password123");
        identity.google(subject, email, "Customer", true, customer.id());
        var secondLogin = postJson("login", Map.of("email", email, "password", "Password123", "rememberMe", false), null);
        var secondSession = (MockHttpSession) secondLogin.getRequest().getSession();

        String adminEmail = UUID.randomUUID() + "@example.test";
        UUID challenge = identity.register("Admin", adminEmail, "Password123");
        identity.verify(challenge, sentCode);
        jdbc.update("update movie_app.users set role = 'ADMIN' where email = ?", adminEmail);
        var adminLogin = postJson("login", Map.of("email", adminEmail, "password", "Password123", "rememberMe", false), null);
        var adminSession = (MockHttpSession) adminLogin.getRequest().getSession();

        mvc.perform(get("/api/v1/admin/users").param("q", email).session(adminSession))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1));
        var token = csrf(adminSession);
        mvc.perform(post("/api/v1/admin/users/" + customer.id() + "/status").session(token.session())
            .header("X-CSRF-TOKEN", token.value()).contentType("application/json").content("{\"status\":\"SUSPENSE\"}"))
            .andExpect(status().isOk());
        assertEquals("SUSPENSE", jdbc.queryForObject("select status from movie_app.users where id = ?", String.class, customer.id()));
        assertEquals("ACCOUNT_SUSPENDED", assertThrows(com.se113.movie_ticket_ms.modules.identity.application.IdentityException.class,
            () -> identity.authenticate(email, "Password123")).code());
        assertThrows(RuntimeException.class, () -> identity.google(subject, email, "Customer", true, null));
        mvc.perform(get("/api/v1/identity/me").session(customerSession)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/users").param("q", email).session(adminSession)).andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].status").value("SUSPENSE"))
            .andExpect(jsonPath("$.items[0].passwordHash").doesNotExist());

        token = csrf(adminSession);
        mvc.perform(post("/api/v1/admin/users/" + customer.id() + "/status").session(token.session())
            .header("X-CSRF-TOKEN", token.value()).contentType("application/json").content("{\"status\":\"ACTIVE\"}"))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/identity/me").session(secondSession)).andExpect(status().isUnauthorized());
        assertEquals(customer.id(), identity.authenticate(email, "Password123").id());
        assertEquals(customer.id(), identity.google(subject, email, "Customer", true, null).id());
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.user_identities where user_id = ?", Integer.class, customer.id()));
    }

    private MvcResult startGoogle(MockHttpSession session, String intent, String returnTo) throws Exception {
        var request = get("/oauth2/authorization/google").param("intent", intent).param("returnTo", returnTo);
        if (session != null) request.session(session);
        return mvc.perform(request).andExpect(status().is3xxRedirection()).andReturn();
    }

    private Map<String, String> query(String url) {
        return Stream.of(URI.create(url).getRawQuery().split("&")).map(pair -> pair.split("=", 2)).collect(Collectors.toMap(
            pair -> URLDecoder.decode(pair[0], StandardCharsets.UTF_8), pair -> URLDecoder.decode(pair[1], StandardCharsets.UTF_8)));
    }

    private MvcResult callback(MvcResult start) throws Exception {
        var params = query(start.getResponse().getRedirectedUrl()); nonce = params.get("nonce");
        return mvc.perform(get("/login/oauth2/code/google").session((MockHttpSession) start.getRequest().getSession())
            .param("code", "test-code").param("state", params.get("state"))).andReturn();
    }

    @Test void emailRegistrationRequiresCodeThenLoginPersistsAndLogoutEndsSession() throws Exception {
        var result = postJson("register", Map.of("fullName", "Customer", "email", email, "password", "Password123", "acceptedTerms", true), null);
        assertEquals(200, result.getResponse().getStatus());
        String challenge = body(result).get("challengeId").asText();
        assertTrue(sentCode.matches("[0-9]{6}"));
        assertEquals("PENDING_VERIFICATION", jdbc.queryForObject("select status from movie_app.users", String.class));
        assertFalse(jdbc.queryForObject("select password_hash from movie_app.users", String.class).contains("Password123"));
        var login = postJson("login", Map.of("email", email, "password", "Password123"), null);
        assertEquals("EMAIL_NOT_VERIFIED", body(login).get("code").asText());
        assertEquals(200, postJson("email-verification/confirm", Map.of("challengeId", challenge, "code", sentCode), null).getResponse().getStatus());
        login = postJson("login", Map.of("email", email, "password", "Password123", "rememberMe", true), null);
        assertEquals(200, login.getResponse().getStatus());
        assertTrue(login.getResponse().getHeaders("Set-Cookie").stream().anyMatch(c -> c.contains("HttpOnly") && c.contains("Max-Age=604800")));
        var session = (MockHttpSession) login.getRequest().getSession();
        mvc.perform(get("/api/v1/identity/me").session(session)).andExpect(status().isOk())
            .andExpect(jsonPath("$.user.role").value("CUSTOMER")).andExpect(jsonPath("$.user.passwordHash").doesNotExist());
        assertEquals(200, postJson("logout", Map.of(), session).getResponse().getStatus());
        mvc.perform(get("/api/v1/identity/me")).andExpect(status().isUnauthorized());
    }

    @Test void csrfMissingAndInvalidInputAreRejected() throws Exception {
        mvc.perform(post("/api/v1/identity/register").contentType("application/json").content("{}"))
            .andExpect(status().isForbidden());
        assertEquals(400, postJson("register", Map.of("fullName", "Customer", "email", email, "password", "Password123", "acceptedTerms", false), null).getResponse().getStatus());
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
    }

    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void g11RegistrationAndResetNeverExposeCredentialMaterial(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        String password = "G11FixturePassword2026!";
        var encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
        var registration = postJson("register", Map.of("fullName", "Customer", "email", email,
            "password", password, "acceptedTerms", true), null);
        assertEquals(200, registration.getResponse().getStatus());
        var response = body(registration);
        assertFalse(response.has("code"));
        assertFalse(response.has("token"));
        assertTrue(encoder.matches(password, jdbc.queryForObject("select password_hash from movie_app.users", String.class)));
        String code = sentCode;
        assertTrue(encoder.matches(code, jdbc.queryForObject("select token_hash from movie_app.email_verifications", String.class)));
        assertEquals(200, postJson("email-verification/confirm", Map.of("challengeId",
            response.path("challengeId").asText(), "code", code), null).getResponse().getStatus());
        var reset = postJson("password-reset", Map.of("email", email), null);
        assertFalse(reset.getResponse().getContentAsString().contains(sentReset));
        String digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
            .digest(sentReset.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(digest, jdbc.queryForObject("select token_hash from movie_app.password_reset_tokens", String.class));
        assertFalse(output.getAll().contains(password));
        assertFalse(output.getAll().contains(sentReset));
        assertFalse(output.getAll().contains(code));
    }

    @Test void duplicateEmailAndInvalidLoginAreRejected() throws Exception {
        register();
        assertThrows(com.se113.movie_ticket_ms.modules.identity.application.IdentityException.class, () -> register());
        var result = postJson("login", Map.of("email", email, "password", "WrongPassword1"), null);
        assertEquals(401, result.getResponse().getStatus());
    }

    @Test void codeFailuresCommitAndLockOutAndExpiredCodesDoNotActivate() {
        UUID challenge = register();
        String wrong = "000000".equals(sentCode) ? "111111" : "000000";
        for (int i = 0; i < 5; i++) assertThrows(RuntimeException.class, () -> identity.verify(challenge, wrong));
        assertEquals(5, jdbc.queryForObject("select failed_attempts from movie_app.email_verifications", Integer.class));
        assertThrows(RuntimeException.class, () -> identity.verify(challenge, sentCode));
        assertEquals("PENDING_VERIFICATION", jdbc.queryForObject("select status from movie_app.users", String.class));
        jdbc.update("update movie_app.email_verifications set created_at=now()-interval '20 minutes', expires_at=now()-interval '10 minutes'");
        assertThrows(RuntimeException.class, () -> identity.verify(challenge, sentCode));
    }

    @Test void resendSupersedesOldChallengeAndCode() {
        UUID old = register(); String oldCode = sentCode;
        assertThrows(RuntimeException.class, () -> identity.resend(old));
        jdbc.update("update movie_app.email_verifications set created_at=now()-interval '2 minutes'");
        UUID next = identity.resend(old);
        assertNotEquals(old, next);
        assertThrows(RuntimeException.class, () -> identity.verify(old, oldCode));
        identity.verify(next, sentCode);
        assertEquals("ACTIVE", jdbc.queryForObject("select status from movie_app.users", String.class));
    }

    @Test void verifiedGoogleCreatesActiveCustomerWithoutCodeAndRestoresSession() throws Exception {
        var callback = callback(startGoogle(null, "register", "/movie-list"));
        assertEquals("http://localhost:5173/movie-list", callback.getResponse().getRedirectedUrl());
        var session = (MockHttpSession) callback.getRequest().getSession();
        var me = mvc.perform(get("/api/v1/identity/me").session(session)).andExpect(status().isOk()).andReturn();
        assertEquals("CUSTOMER", body(me).get("user").get("role").asText());
        assertEquals("ACTIVE", jdbc.queryForObject("select status from movie_app.users", String.class));
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.email_verifications", Integer.class));
        verifyNoInteractions(mail);
        String id = body(me).get("user").get("id").asText();
        email = "changed-at-google@example.com";
        callback = callback(startGoogle(null, "login", "/"));
        me = mvc.perform(get("/api/v1/identity/me").session((MockHttpSession) callback.getRequest().getSession())).andExpect(status().isOk()).andReturn();
        assertEquals(id, body(me).get("user").get("id").asText());
        assertNotEquals(email, body(me).get("user").get("email").asText());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void unverifiedGoogleClaimCannotBeOverriddenByUserInfo(boolean present) throws Exception {
        verified = false;
        includeVerification = present;
        var result = callback(startGoogle(null, "login", "/"));
        assertTrue(result.getResponse().getRedirectedUrl().contains("GOOGLE_EMAIL_NOT_VERIFIED"));
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
    }

    @Test void emailCollisionRequiresExplicitAuthenticatedLinkAndPreservesIdentity() throws Exception {
        var session = passwordSession();
        UUID id = jdbc.queryForObject("select id from movie_app.users", UUID.class);
        var collision = callback(startGoogle(null, "login", "/"));
        assertTrue(collision.getResponse().getRedirectedUrl().contains("ACCOUNT_LINK_REQUIRED"));
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.user_identities", Integer.class));
        var linked = callback(startGoogle(session, "link", "/movie-list"));
        assertEquals("http://localhost:5173/movie-list", linked.getResponse().getRedirectedUrl());
        assertEquals(id, jdbc.queryForObject("select user_id from movie_app.user_identities", UUID.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
    }

    @Test void differentEmailCannotLinkAndTamperedCallbackCannotSupplyLinkIntent() throws Exception {
        var session = passwordSession();
        email = "another@example.com";
        var mismatch = callback(startGoogle(session, "link", "/"));
        assertTrue(mismatch.getResponse().getRedirectedUrl().contains("GOOGLE_EMAIL_MISMATCH"));
        assertEquals("http://localhost:5173/account?googleLinkError=GOOGLE_EMAIL_MISMATCH", mismatch.getResponse().getRedirectedUrl());
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.user_identities", Integer.class));
        mvc.perform(get("/oauth2/authorization/google").param("intent", "link"))
            .andExpect(status().is3xxRedirection());
    }

    @Test void invalidStateRejectsCallbackAndExternalReturnPathFallsBackHome() throws Exception {
        var start = startGoogle(null, "login", "//evil.example/path");
        mvc.perform(get("/login/oauth2/code/google").session((MockHttpSession) start.getRequest().getSession())
            .param("code", "test-code").param("state", "tampered"))
            .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("http://localhost:5173/login?oauthError=GOOGLE_LOGIN_FAILED"));
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
        var success = callback(startGoogle(null, "login", "https://evil.example"));
        assertEquals("http://localhost:5173/", success.getResponse().getRedirectedUrl());
    }

    @ParameterizedTest
    @ValueSource(strings = {"audience", "issuer", "signature", "nonce"})
    void invalidIdTokensNeverProvisionCustomer(String invalid) throws Exception {
        var start = startGoogle(null, "login", "/");
        var params = query(start.getResponse().getRedirectedUrl());
        nonce = "nonce".equals(invalid) ? "wrong-nonce" : params.get("nonce");
        if ("audience".equals(invalid)) audience = "wrong-client";
        if ("issuer".equals(invalid)) issuer = "https://evil.example";
        if ("signature".equals(invalid)) wrongSignature = true;
        mvc.perform(get("/login/oauth2/code/google").session((MockHttpSession) start.getRequest().getSession())
            .param("code", "test-code").param("state", params.get("state")))
            .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("http://localhost:5173/login?oauthError=GOOGLE_LOGIN_FAILED"));
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
    }

    @Test void concurrentGoogleCallbacksCreateOneCustomerAndOneLink() throws Exception {
        try (var workers = Executors.newFixedThreadPool(2)) {
            Callable<UUID> login = () -> identity.google(subject, email, "Customer", true, null).id();
            var results = workers.invokeAll(java.util.List.of(login, login));
            assertEquals(results.get(0).get(), results.get(1).get());
        }
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.user_identities", Integer.class));
    }

    @Test void customerCannotUseAdminOrStaffRoutesAndDisabledSessionExpires() throws Exception {
        var session = passwordSession();
        mvc.perform(get("/api/v1/admin/movies").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/ticket-validation/check-in").session(session)
            .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())).andExpect(status().isForbidden());
        jdbc.update("update movie_app.users set status='DISABLED'");
        mvc.perform(get("/api/v1/identity/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test void googleNeverGrantsProvisionedRolesOrReactivatesDisabledCustomers() {
        var customer = identity.google(subject, email, "Customer", true, null);
        jdbc.update("update movie_app.users set status='DISABLED' where id=?", customer.id());
        assertThrows(RuntimeException.class, () -> identity.google(subject, email, "Customer", true, null));
        assertEquals("DISABLED", jdbc.queryForObject("select status from movie_app.users where id=?", String.class, customer.id()));
        jdbc.update("update movie_app.users set status='ACTIVE', role='ADMIN' where id=?", customer.id());
        assertThrows(RuntimeException.class, () -> identity.google(subject, email, "Customer", true, null));
        assertEquals("ADMIN", jdbc.queryForObject("select role from movie_app.users where id=?", String.class, customer.id()));
    }

    @Test void provisionedStaffPasswordLoginRetainsRoleAndCannotManageAdmin() throws Exception {
        var session = passwordSession();
        jdbc.update("update movie_app.users set role='CINEMA_STAFF'");
        var login = postJson("login", Map.of("email", email, "password", "Password123"), null);
        assertEquals("CINEMA_STAFF", body(login).get("user").get("role").asText());
        mvc.perform(get("/api/v1/admin/movies").session((MockHttpSession) login.getRequest().getSession())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/identity/me").session(session)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void workspacePasswordChangeRequiresOldPasswordAndRevokesOtherSessions(String role) throws Exception {
        var customer = passwordSession();
        var change = Map.of("currentPassword", "Password123", "newPassword", "Replacement123");
        assertEquals(403, postJson("password-change", change, customer).getResponse().getStatus());
        assertEquals(401, postJson("password-change", change, null).getResponse().getStatus());
        jdbc.update("update movie_app.users set role=?", role);
        var current = loginSession(email, "Password123");
        var other = loginSession(email, "Password123");
        var original = identity.authenticate(email, "Password123");

        mvc.perform(post("/api/v1/identity/password-change").session(current)
            .contentType("application/json").content(JSON.writeValueAsString(change))).andExpect(status().isForbidden());
        var wrong = postJson("password-change", Map.of("currentPassword", "Wrong123", "newPassword", "Replacement123"), current);
        assertEquals(400, wrong.getResponse().getStatus());
        assertEquals("INCORRECT_CURRENT_PASSWORD", body(wrong).get("code").asText());
        assertEquals(400, postJson("password-change", Map.of("newPassword", "Replacement123"), current).getResponse().getStatus());
        assertEquals(400, postJson("password-change",
            Map.of("currentPassword", "Password123", "newPassword", "密".repeat(24) + "1"), current).getResponse().getStatus());
        assertEquals(original, identity.authenticate(email, "Password123"));
        mvc.perform(get("/api/v1/identity/me").session(other)).andExpect(status().isOk());

        var changed = postJson("password-change", change, current);
        assertEquals(200, changed.getResponse().getStatus());
        assertEquals("PASSWORD_CHANGED", body(changed).get("status").asText());
        mvc.perform(get("/api/v1/identity/me").session(current)).andExpect(status().isOk())
            .andExpect(jsonPath("$.user.id").value(original.id().toString()));
        mvc.perform(get("/api/v1/identity/me").session(other)).andExpect(status().isUnauthorized());
        assertThrows(RuntimeException.class, () -> identity.authenticate(email, "Password123"));
        var updated = identity.authenticate(email, "Replacement123");
        assertEquals(original.id(), updated.id());
        assertEquals(role, updated.role());
        assertEquals(original.status(), updated.status());
        assertNotEquals("Replacement123", updated.passwordHash());
        verify(mail, never()).passwordReset(anyString(), anyString(), anyString());
    }

    @Test void concurrentWorkspacePasswordChangesCanUseTheOldPasswordOnlyOnce() throws Exception {
        passwordSession();
        jdbc.update("update movie_app.users set role='CINEMA_STAFF'");
        var first = loginSession(email, "Password123");
        var second = loginSession(email, "Password123");
        try (var workers = Executors.newFixedThreadPool(2)) {
            var responses = workers.invokeAll(List.<Callable<Integer>>of(
                () -> postJson("password-change", Map.of("currentPassword", "Password123", "newPassword", "First123"), first).getResponse().getStatus(),
                () -> postJson("password-change", Map.of("currentPassword", "Password123", "newPassword", "Second123"), second).getResponse().getStatus()));
            int firstStatus = responses.get(0).get();
            int secondStatus = responses.get(1).get();
            assertEquals(List.of(200, 401), Stream.of(firstStatus, secondStatus).sorted().toList());
            identity.authenticate(email, firstStatus == 200 ? "First123" : "Second123");
            assertThrows(RuntimeException.class, () -> identity.authenticate(email, firstStatus == 200 ? "Second123" : "First123"));
        }
    }

    @Test void adminCanResetStaffPasswordWithoutChangingAccountStatusOrGrantingAccess() throws Exception {
        passwordSession();
        var customer = identity.authenticate(email, "Password123");
        UUID adminId = UUID.randomUUID(), staffId = UUID.randomUUID();
        jdbc.update("insert into movie_app.users (id,email,full_name,password_hash,role,status) values (?,?,?,?,?,'ACTIVE')",
            adminId, "admin@fixture.test", "Admin", customer.passwordHash(), "ADMIN");
        jdbc.update("insert into movie_app.users (id,email,full_name,password_hash,role,status) values (?,?,?,?,?,'ACTIVE')",
            staffId, "staff@fixture.test", "Staff", customer.passwordHash(), "CINEMA_STAFF");
        var admin = loginSession("admin@fixture.test", "Password123");
        var staff = loginSession("staff@fixture.test", "Password123");
        mvc.perform(post("/api/v1/admin/users/staff/" + staffId + "/password-reset").session(admin)
            .contentType("application/json").content("{\"newPassword\":\"Replacement123\"}")).andExpect(status().isForbidden());
        assertEquals(403, reissueStaffPassword(staffId, "Replacement123", staff).getResponse().getStatus());
        assertEquals(404, reissueStaffPassword(adminId, "Replacement123", admin).getResponse().getStatus());
        assertEquals(404, reissueStaffPassword(customer.id(), "Replacement123", admin).getResponse().getStatus());
        var changed = reissueStaffPassword(staffId, "Replacement123", admin);
        assertEquals(200, changed.getResponse().getStatus());
        assertEquals(1, body(changed).size());
        assertEquals("STAFF_PASSWORD_RESET", body(changed).get("status").asText());
        mvc.perform(get("/api/v1/identity/me").session(staff)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/identity/me").session(admin)).andExpect(status().isOk());
        assertThrows(RuntimeException.class, () -> identity.authenticate("staff@fixture.test", "Password123"));
        assertEquals(staffId, identity.authenticate("staff@fixture.test", "Replacement123").id());

        jdbc.update("update movie_app.users set status='SUSPENSE' where id=?", staffId);
        assertEquals(200, reissueStaffPassword(staffId, "Suspended123", admin).getResponse().getStatus());
        assertEquals("SUSPENSE", jdbc.queryForObject("select status from movie_app.users where id=?", String.class, staffId));
        assertThrows(RuntimeException.class, () -> identity.authenticate("staff@fixture.test", "Suspended123"));
        verify(mail, never()).passwordReset(anyString(), anyString(), anyString());
    }

    private MockHttpSession loginSession(String accountEmail, String password) throws Exception {
        var result = postJson("login", Map.of("email", accountEmail, "password", password), null);
        assertEquals(200, result.getResponse().getStatus());
        return (MockHttpSession) result.getRequest().getSession();
    }

    private MvcResult reissueStaffPassword(UUID id, String newPassword, MockHttpSession session) throws Exception {
        var csrf = csrf(session);
        return mvc.perform(post("/api/v1/admin/users/staff/" + id + "/password-reset").session(csrf.session())
            .header("X-CSRF-TOKEN", csrf.value()).contentType("application/json")
            .content(JSON.writeValueAsString(Map.of("newPassword", newPassword)))).andReturn();
    }

    @Test void customerProfilePersistsAndKeepsTheCurrentSession() throws Exception {
        var session = passwordSession();
        var before = body(mvc.perform(get("/api/v1/identity/me").session(session)).andReturn()).get("user");
        var changed = postJson("profile", Map.of("fullName", "Updated Customer", "phone", "+84 901234567"), session);
        assertEquals(200, changed.getResponse().getStatus());
        assertEquals("PROFILE_UPDATED", body(changed).get("status").asText());
        var profile = mvc.perform(get("/api/v1/identity/profile").session(session)).andReturn();
        assertEquals(200, profile.getResponse().getStatus());
        assertEquals(before.get("id").asText(), body(profile).get("id").asText());
        assertEquals(email, body(profile).get("email").asText());
        assertEquals("Updated Customer", body(profile).get("fullName").asText());
        assertEquals("+84 901234567", body(profile).get("phone").asText());
        assertEquals("+84 901234567", jdbc.queryForObject("select phone from movie_app.users", String.class));
        mvc.perform(post("/api/v1/identity/profile").session(session).contentType("application/json")
            .content("{\"fullName\":\"Forged\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/identity/profile")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/tickets/mine")).andExpect(status().isUnauthorized());
        assertEquals(0, body(mvc.perform(get("/api/v1/tickets/mine").session(session)).andReturn()).get("tickets").size());
        jdbc.update("update movie_app.users set role='CINEMA_STAFF'");
        var staff = postJson("login", Map.of("email", email, "password", "Password123"), null);
        var staffSession = (MockHttpSession) staff.getRequest().getSession();
        mvc.perform(get("/api/v1/tickets/mine").session(staffSession)).andExpect(status().isForbidden());
        assertEquals(403, postJson("profile", Map.of("fullName", "Staff", "phone", ""), staffSession).getResponse().getStatus());
    }

    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void provisionedRolesCannotEditProfile(String role) throws Exception {
        passwordSession();
        jdbc.update("update movie_app.users set role=?", role);
        var login = postJson("login", Map.of("email", email, "password", "Password123"), null);
        var session = (MockHttpSession) login.getRequest().getSession();
        String id = body(login).get("user").get("id").asText();
        var saved = postJson("profile", Map.of("fullName", "  Updated team member  ", "phone", "+84 901234567"), session);
        assertEquals(403, saved.getResponse().getStatus());
        var profile = mvc.perform(get("/api/v1/identity/profile").session(session)).andExpect(status().isOk()).andReturn();
        assertEquals(id, body(profile).get("id").asText());
        assertEquals(role, body(profile).get("role").asText());
        assertEquals(email, body(profile).get("email").asText());
        assertEquals("Customer", body(profile).get("fullName").asText());
        assertNull(jdbc.queryForObject("select phone from movie_app.users", String.class));
        mvc.perform(post("/api/v1/identity/profile").session(session).contentType("application/json")
            .content("{\"fullName\":\"Forged\"}")).andExpect(status().isForbidden());
        if ("CINEMA_STAFF".equals(role))
            mvc.perform(get("/api/v1/admin/movies").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/tickets/mine").session(session)).andExpect(status().isForbidden());
    }

    @ParameterizedTest @ValueSource(strings = {"CUSTOMER"})
    void passwordResetIsOneTimeAndRevokesExistingSession(String role) throws Exception {
        passwordSession();
        jdbc.update("update movie_app.users set role=?", role);
        var login = postJson("login", Map.of("email", email, "password", "Password123"), null);
        var session = (MockHttpSession) login.getRequest().getSession();
        var accountBeforeReset = identity.authenticate(email, "Password123");
        identity.requestPasswordReset(email);
        String token = sentReset;
        identity.resetPassword(token, "ChangedPassword123");
        assertThrows(RuntimeException.class, () -> identity.resetPassword(token, "AnotherPassword123"));
        assertThrows(RuntimeException.class, () -> identity.authenticate(email, "Password123"));
        assertTrue(identity.authenticate(email, "ChangedPassword123").active());
        assertEquals(accountBeforeReset.id(), identity.authenticate(email, "ChangedPassword123").id());
        assertEquals(role, identity.authenticate(email, "ChangedPassword123").role());
        mvc.perform(get("/api/v1/identity/me").session(session)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest @ValueSource(strings = {"ADMIN", "CINEMA_STAFF"})
    void provisionedRolesCannotRequestResetOrRedeemAnEarlierCustomerToken(String role) throws Exception {
        passwordSession();
        identity.requestPasswordReset(email);
        String oldToken = sentReset;
        var before = identity.authenticate(email, "Password123");
        int tokens = jdbc.queryForObject("select count(*) from movie_app.password_reset_tokens", Integer.class);
        jdbc.update("update movie_app.users set role=? where id=?", role, before.id());
        reset(mail);
        var response = postJson("password-reset", Map.of("email", email), null);
        assertEquals(200, response.getResponse().getStatus());
        assertEquals("REQUEST_ACCEPTED", body(response).get("status").asText());
        assertEquals(tokens, jdbc.queryForObject("select count(*) from movie_app.password_reset_tokens", Integer.class));
        verifyNoInteractions(mail);
        var denied = postJson("password-reset/confirm", Map.of("token", oldToken, "password", "ChangedPassword123"), null);
        assertEquals(400, denied.getResponse().getStatus());
        assertEquals("INVALID_RESET_TOKEN", body(denied).get("code").asText());
        assertEquals(before.id(), identity.authenticate(email, "Password123").id());
        assertEquals(before.passwordHash(), identity.authenticate(email, "Password123").passwordHash());
    }

    @Test void googleCustomerCanCreateFirstPasswordWithoutLosingGoogleIdentity() throws Exception {
        var googleLogin = callback(startGoogle(null, "register", "/"));
        var session = (MockHttpSession) googleLogin.getRequest().getSession();
        var account = identity.google(subject, email, "Google Customer", true, null);
        assertNull(account.passwordHash());
        assertThrows(RuntimeException.class, () -> identity.authenticate(email, "NewPassword123"));

        var request = postJson("password-reset", Map.of("email", email), null);
        assertEquals(200, request.getResponse().getStatus());
        assertEquals("REQUEST_ACCEPTED", body(request).get("status").asText());
        verify(mail).passwordReset(eq(email), anyString(), eq(account.fullName()));
        var token = sentReset;
        assertNotNull(token);
        var confirm = postJson("password-reset/confirm", Map.of("token", token, "password", "NewPassword123"), null);
        assertEquals(200, confirm.getResponse().getStatus());
        assertEquals("PASSWORD_RESET", body(confirm).get("status").asText());
        assertEquals(account.id(), identity.authenticate(email, "NewPassword123").id());
        assertEquals(account.id(), identity.google(subject, email, "Google Customer", true, null).id());
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.user_identities", Integer.class));
        assertThrows(RuntimeException.class, () -> identity.resetPassword(token, "AnotherPassword123"));
        mvc.perform(get("/api/v1/identity/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test void expiredResetTokenCannotChangePassword() throws Exception {
        passwordSession();
        identity.requestPasswordReset(email);
        jdbc.update("update movie_app.password_reset_tokens set created_at=now()-interval '31 minutes', expires_at=now()-interval '1 minute'");
        var result = postJson("password-reset/confirm", Map.of("token", sentReset, "password", "ChangedPassword123"), null);
        assertEquals(400, result.getResponse().getStatus());
        assertEquals("INVALID_RESET_TOKEN", body(result).get("code").asText());
        assertTrue(identity.authenticate(email, "Password123").active());
    }

    @Test void mailFailureRollsBackRegistration() {
        doThrow(new IdentityMail.DeliveryUnavailable())
            .when(mail).verification(anyString(), anyString());
        assertThrows(RuntimeException.class, () -> register());
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
    }

    @Test void mailFailureReturnsServiceUnavailableWithoutCreatingAccount() throws Exception {
        doThrow(new IdentityMail.DeliveryUnavailable()).when(mail).verification(anyString(), anyString());
        var result = postJson("register", Map.of("fullName", "Customer", "email", email,
            "password", "Password123", "acceptedTerms", true), null);
        assertEquals(503, result.getResponse().getStatus());
        assertEquals("EMAIL_UNAVAILABLE", body(result).get("code").asText());
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.users", Integer.class));
        assertEquals(0, jdbc.queryForObject("select count(*) from movie_app.email_verifications", Integer.class));
    }

    @Test void failedResendPreservesPreviousChallenge() {
        UUID original = register();
        String originalCode = sentCode;
        jdbc.update("update movie_app.email_verifications set created_at=now()-interval '2 minutes'");
        doThrow(new IdentityMail.DeliveryUnavailable()).when(mail).verification(anyString(), anyString());
        assertThrows(IdentityMail.DeliveryUnavailable.class, () -> identity.resend(original));
        assertEquals(1, jdbc.queryForObject("select count(*) from movie_app.email_verifications", Integer.class));
        identity.verify(original, originalCode);
        assertTrue(identity.authenticate(email, "Password123").active());
    }

    @ParameterizedTest
    @ValueSource(strings = {"//evil.example", "/\\evil.example", "/%2f%2fevil.example", "https://evil.example", "/api/v1/identity/me", "/oauth2/authorization/google"})
    void unsafeReturnPathsAreRejected(String path) { assertEquals("/", GoogleAuthorizationRequests.safeReturnTo(path)); }
}
