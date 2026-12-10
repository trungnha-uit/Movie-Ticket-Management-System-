G2 delivery 2026-11-25: Customer-only profile editing, Profile Google link and
verified email change are implemented. V7 adds durable actor/key retry results;
the backend requires the V3 reset-revocation column. See [G2 evidence](../reports/g2-implementation.md).

# Identity backend

Identity implements ID-01, ID-02, ID-04 and the backend password-reset flow in ID-03.

Role-boundary update 2026-11-19: Google sign-in/linking and public registration
verification are Customer-only. A Google email matching a provisioned Admin/Staff
account is denied without inviting a link. Admin/Staff use provisioned password
credentials and cannot use Customer recovery. See [correction evidence](../reports/identity-role-boundaries-2026-11-19.md)
and G2 for remaining self-service UI/profile/email work.
It uses the existing `movie_app.users`, `user_identities`, `email_verifications`
and `password_reset_tokens` tables. No schema migration is applied by startup.
Profile name/phone read/update endpoints are described in [Customer account](customer-account.md).
Verified email-change endpoints are implemented by G2; see [email change](email-change.md).

## Provisioned Admin and Cinema Staff accounts

Admin can open **Users → Add Staff** and enter the staff member's name, email
and initial password. Identity creates an active `CINEMA_STAFF` account with
no Cinema assignment. Admin then uses **Assign Cinema** on the new row. See
[ADR 0022](../adr/0022-admin-staff-provisioning.md).

For operator provisioning, an operator with access to the application database can create a fresh account in
`movie_app.users`. Generate a BCrypt hash locally with Spring Security's
`BCryptPasswordEncoder` and pass only the hash to the database. Use the
account holder's own email address and deliver the password privately.

```sql
INSERT INTO movie_app.users (email, full_name, password_hash, role, status)
VALUES ('staff@example.com', 'Example Staff', '<bcrypt-hash>', 'CINEMA_STAFF', 'ACTIVE');
```

Replace the sample email, name and hash. Use `ADMIN` instead of `CINEMA_STAFF`
when provisioning an Admin. Leave `email_verified_at` unset unless there is
separate verification evidence. Both roles sign in with email and password at
`/login`. For Staff, an Admin then opens `/admin/users`, selects **Assign
Cinema** on the Staff row and saves the assignment. See
[counter sales](g8-counter-sales.md).

## Google activation and linking

Spring Security validates Google's OIDC signature, issuer, audience, expiration,
nonce and OAuth state. Identity reads `email_verified` from the validated ID token,
not request parameters or an unsigned browser response. Verified Google registration
creates an ACTIVE Customer, records `email_verified_at` and links the stable `sub`
in one transaction. It sends no code. False/missing verification rejects Google
login and offers email/password registration.

An existing Google link resolves the same Customer ID without replacing their
active email, name, Bookings or Tickets. Disabled accounts and non-Customers cannot
use public Google login. A matching email alone does not merge an unlinked account.
On `ACCOUNT_LINK_REQUIRED`, the frontend explicitly offers `SIGN IN AND LINK GOOGLE`;
password sign-in precedes a new OAuth request with `intent=link`. Link intent is
bound to the saved authorization request/state and the same active Customer session.
The verified Google email must equal that Customer's current email. Identity links
are immutable; concurrent callbacks cannot create duplicate Customers or links.

## Render and Vercel

The database must already have V1 applied, with the trusted backend role's required
privileges/RLS policies. Follow the [migration README](../../backend/src/main/resources/db/migration/README.md).
This change does not apply SQL to Supabase or enable Flyway automatically.

Render environment:

```dotenv
SPRING_PROFILES_ACTIVE=prod
FRONTEND_URL=https://movie-ticket-management-system-azure.vercel.app
GOOGLE_CLIENT_ID=<Google OAuth client_id>
GOOGLE_CLIENT_SECRET=<Google OAuth client_secret>
GOOGLE_REDIRECT_URI=https://movie-ticket-management-system-azure.vercel.app/login/oauth2/code/google
```

Keep existing `POSTGRES_*` settings. Register `GOOGLE_REDIRECT_URI` exactly as an
authorized redirect URI in Google Cloud. Vercel must proxy `/api/:path*`,
`/oauth2/:path*` and `/login/oauth2/code/:path*` to the same Render backend, before
the SPA fallback. The checked-in callback rewrite fixes a missing `.onrender.com`.

For production diagnosis, open `/oauth2/authorization/google` on Vercel and check
that the redirect reaches Google's sign-in page. If the error occurs after signing
in, record the Google error or the app's `oauthError` value. Confirm that Render
has the matching Web application client ID and secret from Google Cloud. Check
the configured Google Auth Platform audience if Google rejects the account.
Google's Testing test-user list has an exception for the `openid profile email`
scopes used here. If the app reports `ACCOUNT_LINK_REQUIRED`, sign in with the
existing password and link Google from Profile. Use the localhost callback only
for local Vite.

### Database connection budget

All application instances using the same Supabase session pool share its capacity.
The observed project limit is 15 session clients. Hikari defaults to a pool of ten
with the same minimum idle count, so a local backend plus Render or an overlapping
deployment can exhaust that limit before Hibernate reads JDBC metadata.

The backend and Compose default to at most three connections per instance,
zero minimum idle connections and a 60-second idle timeout. These are deployment
settings, not a change to the 50-customer-session demonstration target. Reassess
the total connection budget before increasing instance count or pool size; reserve
headroom for an old/new deployment overlap and other clients. Load performance
must be measured separately.

For an existing Render deployment, set these Environment variables and redeploy:

```dotenv
SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE=3
SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE=0
SPRING_DATASOURCE_HIKARI_IDLE_TIMEOUT=60000
```

Apply local Compose changes with `docker compose up -d backend`; this recreates
the backend with the environment overrides without rebuilding the image. A JVM
already running with its old pool keeps its connections until it closes them or
is restarted. Close unneeded application instances using this project database.

When startup shows `Unable to determine Dialect without JDBC metadata`, inspect
the preceding JDBC error. `FATAL: (EMAXCONNSESSION)` means the session pool is full;
setting a Hibernate dialect does not free any connections. Do not kill unrelated
database sessions or change pooler mode to address that symptom.
See [Hikari configuration](https://github.com/brettwooldridge/HikariCP#gear-configuration-knobs-baby)
and [Supabase connection pooling limits](https://supabase.com/docs/guides/database/connecting-to-postgres/pooling-and-limits).

Vercel build environment:

```dotenv
VITE_IDENTITY_API_URL=/api/v1/identity
VITE_GOOGLE_AUTH_URL=/oauth2/authorization/google
```

The frontend defaults to these same-origin API and Google entry paths when the
variables are absent or empty. Both login and registration use the backend OIDC
flow; registration requires accepting terms before starting Google.

For local Google login, set `SPRING_PROFILES_ACTIVE=dev,google`,
`GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`,
`GOOGLE_REDIRECT_URI=http://localhost:5173/login/oauth2/code/google` and
`FRONTEND_URL=http://localhost:5173` in the ignored root `.env`. Register that exact
callback in Google Cloud and open Vite at `http://localhost:5173`. Docker Compose
forwards these settings. The optional `google` profile enables local OIDC; `dev`
alone still supports email/password without Google credentials. Production
continues to use `prod` with the deployed callback above.

If clicking Google locally immediately returns a 404 Whitelabel page at
`/oauth2/authorization/google`, check the running backend profile with
`docker compose exec -T backend printenv SPRING_PROFILES_ACTIVE`. A container
running only `dev` does not load `application-google.yml` and has no Google OIDC
registration. Supply both Google credentials in the root `.env`, set
`SPRING_PROFILES_ACTIVE=dev,google`, and run `docker compose up -d --build backend`.
Changing `.env` without recreating the running container does not update its
environment. The entry endpoint should then redirect to Google; completing login
also requires the exact local callback registered in Google Cloud. Do not enable
the `google` profile with empty credentials or paste secrets into logs or chat.

Rebuild Vercel after changing these values. Cookies are host-only, HttpOnly, Path=/,
SameSite=Lax and Secure in production. Keep OAuth entry, callback and subsequent
API requests on that same public frontend origin. Redirect destinations are a fixed
frontend origin plus an allowed local page path; arbitrary `returnTo` URLs are rejected.
Use `/api/v1/health` for Render health checks (HTTP startup only).

Frontend Identity actions allow up to 180 seconds (three minutes) per request,
including the preceding CSRF request, to accommodate Render free-plan startup.
Responses are processed as soon as they arrive; this is a timeout, not a fixed delay.

## Workspace password management

Admin and Cinema Staff open **Change password** in the signed-in sidebar.
`POST /api/v1/identity/password-change` accepts `currentPassword` and
`newPassword` and returns `PASSWORD_CHANGED`. Verification and replacement
run in one account transaction. Only the initiating session is refreshed.

Admin opens **Reset password** on a Staff row in Users.
`POST /api/v1/admin/users/staff/{id}/password-reset` accepts `newPassword`
and returns `STAFF_PASSWORD_RESET`. Identity checks the target role, records
the Admin and target IDs in the application log and expires the Staff member's
earlier sessions. The replacement uses the same password policy as provisioning.
Both endpoints require CSRF. Credentials are omitted from responses.
See [ADR 0023](../adr/0023-workspace-password-management.md).

## Email/password accounts

Passwords use BCrypt, with at least eight characters including a number and at most
72 UTF-8 bytes. Registration creates only a pending Customer and sends a six-digit
code through Resend's HTTPS email API. Code hashes are salted, expire after ten minutes and allow five
incorrect attempts. Resend waits sixty seconds and supersedes the previous challenge.
Email delivery failure rolls back registration/challenge creation.

Configure the backend locally in the ignored root `.env`, or in Render's environment:

```dotenv
RESEND_API_KEY=<Resend API key>
IDENTITY_MAIL_FROM=The Lumiere <noreply@your-verified-domain.example>
IDENTITY_MAIL_PROVIDER=resend
```

Local Docker Compose forwards these three mail settings from the root `.env`
to the backend container. For Render, set them in the service environment;
the local ignored `.env` is not part of the Docker image or Git deployment.
The frontend continues to call `/api/v1/identity` through the Vercel proxy,
so the Resend key and sender do not need frontend build variables.

`resend` is the default provider. The sender must belong to a verified Resend domain;
`onboarding@resend.dev` can only send to the Resend account owner's email while testing.
The API key alone does not configure a sender. No live email is sent by automated tests.
See [Resend's send email contract](https://resend.com/docs/api-reference/emails/send-email).

Publish both aliases in the Resend account that owns Render's `RESEND_API_KEY`.
`email-verification` requires a String variable `VERIFICATION_CODE` for the
six-digit code (including any leading zero) used for registration, resend and
email changes. Its body should show the code and its ten-minute validity.
`password-reset` requires String variables `RESET_URL` and `USER_NAME`.
Resend supplies both email bodies from the published templates.

Identity sends verification and password-reset emails through its `IdentityMail`
application contract. The Resend adapter has bounded connection/read timeouts,
checks the returned email ID and converts provider/network errors into a sanitized
`503 EMAIL_UNAVAILABLE`. Registration and resend transactions roll back if sending
fails; resend does not invalidate the previous code when delivery fails.
The adapter does not automatically retry ambiguous delivery failures.
For a verified ACTIVE Customer whose reset returns `EMAIL_UNAVAILABLE`, check
Render logs for the template alias and provider HTTP status and match the request
time in Resend Logs. Check the API key's account/sender scope, verified sender
domain, published alias and exact variable names. Render logs omit the provider
response body, recipient, verification code and reset URL.

SMTP remains available for existing environments: explicitly set
`IDENTITY_MAIL_PROVIDER=smtp`, `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`,
`SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` and `IDENTITY_MAIL_FROM`.
STARTTLS is required for SMTP. Google verified-email login works without email delivery. Never log
codes/reset tokens or expose mail/provider credentials through `VITE_*` variables.

## REST contract

All paths below are under `/api/v1/identity`. Mutation endpoints require the
`X-CSRF-TOKEN` returned by GET `/csrf`, with the same session cookie. Fetch a fresh
CSRF token after login/logout. Security responses are JSON 401/403 rather than
redirecting API calls to a generated login form.

| Method/path | Request / response |
|---|---|
| GET `/csrf` | `{token, headerName}`; no-store |
| POST `/register` | `{fullName,email,password,acceptedTerms:true}` -> `VERIFICATION_REQUIRED`, `challengeId` |
| POST `/email-verification/confirm` | `{challengeId,code}` -> `EMAIL_VERIFIED` |
| POST `/email-verification/resend` | `{challengeId}` -> `VERIFICATION_REQUIRED`, new `challengeId` |
| POST `/login` | `{email,password,rememberMe}` -> `AUTHENTICATED`, public `user` |
| GET `/me` | `AUTHENTICATED`, `{id,email,fullName,role}`; no-store |
| POST `/logout` | Invalidates session/cookie -> `SIGNED_OUT` |
| POST `/password-reset` | `{email}` -> `REQUEST_ACCEPTED` for eligible requests; `404 ACCOUNT_NOT_FOUND` if absent; `403 ACCOUNT_UNAVAILABLE` with administrator contact guidance if status is not `ACTIVE` |
| POST `/password-reset/confirm` | `{token,password}` -> `PASSWORD_RESET`; token expires after thirty minutes and is one-time |

Active Google-registered Customers may request the same reset link even before
they have a password. A valid reset creates their first BCrypt password on the
existing Customer account. The Google provider link and Customer ID stay intact,
so both Google and email/password sign-in work afterward. The email goes only to
the current verified account email. Missing accounts return `ACCOUNT_NOT_FOUND`;
accounts whose status is not `ACTIVE` return `ACCOUNT_UNAVAILABLE` and must contact
an administrator (owner decision, 2026-10-20). Owner decision (2026-11-17, D04),
[ADR 0011](../adr/0011-customer-profile-and-password-reset-roles.md), replaces the
2026-10-25 Admin exception: only ACTIVE verified Customers may request and redeem
reset tokens. Admin and Cinema Staff are ineligible regardless of verified email.
No reset token/email is issued for those roles; an earlier Admin token must not
pass current eligibility checks on redemption. A generic `REQUEST_ACCEPTED` does
not prove that an ineligible account was sent a reset email; no new role-specific
public error is mandated here. The 2026-11-19 role-boundary fix restricts
`canResetPassword` to Customer at request and redemption, including old tokens.
Account role/status or
email verification must not be changed simply to enable a reset.

An Admin reset acknowledgement without email delivery is not
a mail failure to fix by restoring Admin eligibility. Public endpoints remain
reachable before login, but the target account must meet Customer eligibility.
Registration confirmation/resend also reject non-Customer challenges. The security
allowlist names only the exact POST endpoints rather than an email-verification
wildcard. Eligible Customer resets keep the configured
Resend sender/template and the existing token/session protections. D04 adds no
administrative recovery endpoint or alternative provisioning process.

Both Resend and SMTP reset emails contain a clickable link built from the backend's
trusted `identity.frontend-url`: `/reset-password#token=<opaque-token>`.
Resend uses the published template alias `password-reset`, passing `RESET_URL`
as that link and `USER_NAME` as the account's stored full name. The request contains
no inline `text`/`html`; the template owns the email body and should explain that
the link expires in thirty minutes and can be used once. Keep the template published
in the same Resend account as `RESEND_API_KEY`. No additional environment variable
is needed. SMTP continues to use the inline plain-text message.
The fragment keeps the token out of HTTP request URLs and referrer headers.
The frontend reads it automatically, asks for a new password and confirmation,
then submits the token to the CSRF-protected confirm API. Opening the link alone
does not consume it. Success clears passwords and removes the token from the
current browser history entry, then offers sign-in. Missing, invalid, expired or
used tokens offer a new reset-link request. Tokens remain hashed in storage,
expire after thirty minutes and are single-use; password reset revokes older sessions.
Set `FRONTEND_URL` to the origin where the user should open the password form.
Login and reset requests are throttled
in the current backend instance. Registration always creates CUSTOMER; seeded Admin
and Cinema Staff can use password login with their existing database role.
`/api/v1/admin/**` requires ADMIN and `/api/v1/ticket-validation/**` requires
CINEMA_STAFF. New protected controllers must also declare their role rules.

Session IDs rotate on authentication. Password login normally lasts thirty idle
minutes; remember-me gives a seven-day idle session and persistent session cookie.
Password changes, account disabling or account updates invalidate older sessions
on their next request. Sessions and local rate-limit counters are in memory and
reset on deployment. Do not scale this implementation to multiple backend instances
without shared session/rate-limit storage.

## Verification

Create the isolated PostgreSQL test container from the repository root:

```powershell
docker run -d --name movie-ticket-identity-tests -p 127.0.0.1:15432:5432 -e POSTGRES_DB=identity_tests -e POSTGRES_USER=identity_tests -e POSTGRES_PASSWORD=identity_tests_local_only postgres:17
```

Run from `backend/`:

```powershell
$env:TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:15432/identity_tests'
$env:TEST_DB_USER = 'identity_tests'
$env:TEST_DB_PASSWORD = 'identity_tests_local_only'
.\mvnw.cmd -B -ntp '-DargLine=-Duser.timezone=UTC' test
.\mvnw.cmd -B -ntp -DskipTests package
```

The Identity integration class is opt-in for that exact loopback database. It applies
V1 there if absent, resets test data and validates real PostgreSQL transactions.
A loopback OIDC provider signs tokens to test the complete Spring OAuth callback,
including invalid signature, issuer, audience, nonce/state, account collisions,
authenticated linking, concurrency, CSRF, email code limits and session revocation.
UTC avoids the host JVM's legacy `Asia/Saigon` alias on PostgreSQL images without it.

From the repository root, run browser acceptance tests:

```powershell
node tests/test-data/run-identity-e2e.mjs
```

The equivalent npm command is `npm.cmd run test:e2e:identity`. The runner creates
a unique temporary root before importing TestCafe to avoid reusing a profile
still held by an earlier Chrome process. To check browser startup independently
of Identity/database setup, run `npm.cmd run test:e2e:browser`.

The runner requires that named test container and the packaged JAR. It creates a
separate `g2_identity_browser_tests` database/schema in that container if absent, so
backend integration resets cannot affect browser tests. It starts
the backend on 18080, Vite on 15173 and fake OIDC/Resend on 19090, all
on loopback, then runs TestCafe in headless Chrome. Set `IDENTITY_TEST_BROWSER` to use
another installed TestCafe browser. Test artifacts go to ignored `artifacts/identity-e2e`.
It does not use live Google credentials or mail. Stop the test database when done
with `docker stop movie-ticket-identity-tests`; retain it with `docker start` for later runs.

`ResendIdentityMailTests` runs without a database using a loopback HTTP server.
It covers mail content/authentication, missing configuration, rejected provider
requests, invalid success responses, connection failures and provider selection:

```powershell
.\mvnw.cmd -B -ntp '-Dtest=ResendIdentityMailTests' test
```
