# Running tests

G10 uses the same loopback PostgreSQL container. Create an isolated database
`g10_tests`, then run the Maven selection from `backend` with JDK 21:

```powershell
$env:G6_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:15433/g10_tests'
.\mvnw.cmd '-Dtest=G6IntegrationTests,AdminDashboardTests,AdminDashboardSecurityTests,ReportWorkbookTests' test
```

From the repository root, run `node tests/test-data/check-database-alignment.mjs`.
For TestCafe, set `PAGE_TEST_SUITES` to `admin-reports,admin-dashboard` and run
`npm.cmd run test:e2e:pages`. See [G10 traceability](../../tests/traceability/g10-reporting.md).

G9 uses the native G6 integration and browser runners below. The isolated fake
provider exercises refund review, final failure, uncertain result recovery and
completion. See [G9 verification](../../tests/traceability/g9-customer-refunds.md).

G8 uses the same isolated runners for cash, transfer, printing and whole-group
admission. See the [G8 evidence](../../tests/traceability/g8-counter-sales.md).

G7 uses the isolated G6 runners below for online issuance, My Tickets and Staff
check-in. For the UI regression set `$env:PAGE_TEST_SUITES = "account,staff-check-in"`
in PowerShell and run `npm.cmd run test:e2e:pages`. See the
[G7 evidence](../../tests/traceability/g7-ticket-validation.md).

G6 Payment: with `movie-ticket-g1-tests` running, execute
`node tests/test-data/run-g6-checks.mjs` to package the backend and run native
API/transaction/concurrency checks on fixed loopback `g6_tests`. Then run
`node tests/test-data/run-g6-e2e.mjs` for TestCafe against `g6_browser_tests`, real
backend and authenticated external fake provider. Provider selection is isolated
from real `.env` settings. `--unit-regression` on the checks runner runs backend
unit/security tests excluding integration/persistence/live-DB smoke and writes a
separate log. SQL regression: `node tests/test-data/check-database-alignment.mjs`.
Evidence goes under ignored `artifacts/g6-e2e/` and `artifacts/schema-validation/`.
SePay code-extraction smoke has its own [report](../reports/g6-sepay-code-smoke.md);
PayPal and SePay localhost-webhook smoke are deferred by the owner. These commands
do not deploy migrations or prove live provider processing.

G4 Scheduling: `node tests/test-data/run-g4-checks.mjs` packages with JDK 21,
runs native HTTP/transaction checks on fixed local `g4_tests`, then TestCafe on
`g4_browser_tests` (Docker container `movie-ticket-g1-tests`, port 15433). Public
fixtures create fresh legal synthetic purchases; they do not alter older purchases.
Use `--backend-only`, `--unit-regression` or `--ui-regression` for focused runs.
The UI regression includes mocked public Showtime failure/retry/filter checks;
`node tests/test-data/run-g4-e2e.mjs` runs real-backend browser workflows against
the already packaged JAR. Evidence is ignored under `artifacts/g4-e2e/`. See
[G4 delivery](../reports/g4-implementation.md) for actual results and G5/G6 limits.

G3 Catalog/Venue: with `movie-ticket-g1-tests` running, execute
`node tests/test-data/run-g3-checks.mjs` from the root. It uses only fixed local
`g3_tests` / `g3_browser_tests`, rehearses V8 over populated V7 databases with
unchanged table fingerprints, packages with JDK 21 and runs native checks plus
three real-backend TestCafe workflows. `--backend-only` omits the browser;
`--unit-regression` runs isolated unit/security tests excluding the live-DB smoke;
`--ui-regression` runs the mocked page-recovery/Admin Movie/dashboard regression.
Logs, JSON and screenshots are in ignored `artifacts/g3-e2e/`.
See [G3 contract](../design/g3-catalog-venue.md) and [delivery](../reports/g3-implementation.md).

Run these commands in PowerShell. The backend requires JDK 21. If `java -version` does not use Java 21, select that JDK before installing dependencies or running Maven:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot'
```

This path is an example from the current development machine. Replace it with the path to your JDK 21 installation. If `JAVA_HOME` is already configured correctly, you do not need to set it again.

Install dependencies from the repository root as described in the [framework setup guide](frameworks.md):

```powershell
npm.cmd install
```

## Backend: JUnit and Spring Boot Test

From the repository root:

```powershell
cd backend
.\mvnw.cmd test
```

Backend tests include the startup/database smoke test, isolated Identity integration
tests and the Resend adapter tests. Identity integration tests are enabled only
when `TEST_DB_URL` points to the dedicated loopback `identity_tests` database.
See [Identity setup](../design/identity.md) for the full database preparation.

Spring Boot reads the root `.env` file automatically. The `test` profile prefers `TEST_DB_URL`, `TEST_DB_USER`, and `TEST_DB_PASSWORD`. If those variables are absent, the current startup smoke test uses the existing `POSTGRES_*` values from `.env`; you do not need to enter database variables in the terminal. Before adding tests that write or delete data, configure `TEST_DB_*` for a separate test database.

## Frontend: lint and build checks

Return to the repository root and run:

```powershell
cd ..
npm.cmd run lint:frontend
npm.cmd run build:frontend
```

These commands check lint, TypeScript, and the production build. They are not unit tests. Vitest and React Testing Library are not installed yet, and the repository has no frontend unit tests or `npm test` script.

## TestCafe: browser E2E tests

Run all commands below from the repository root. Chrome must be installed.
The project runners give each invocation a separate temporary/profile directory
under ignored `artifacts/testcafe-runtime/` before importing TestCafe.

### Browser connection check

This checks browser startup and access to a local HTML page without starting the
application or using a database:

```powershell
npm.cmd run test:e2e:browser
```

### Identity workflows

Start Docker Desktop and prepare the test PostgreSQL container and backend JAR
as described in [Identity setup](../design/identity.md). If the container already
exists:

```powershell
docker start movie-ticket-identity-tests
cd backend
.\mvnw.cmd -B -ntp -DskipTests package
cd ..
npm.cmd run test:e2e:identity
```

The runner starts its own backend, Vite and fake Google/Resend services. It uses a
separate browser-test database, never live Google or email credentials. The workflows cover registration/verification/session/logout, password recovery,
Google registration/linking, verified email change, callback failure recovery and
provisioned-role boundaries. The runner uses `g2_identity_browser_tests`, installs
the V1-V7 generated target only if empty, requires V7 on reuse, and seeds two
synthetic provisioned users with local-only test passwords.

Default browser: `chrome:headless`. To see the browser, set this before running
the browser check or Identity runner:

```powershell
$env:IDENTITY_TEST_BROWSER = 'chrome'
npm.cmd run test:e2e:identity
```

Use `Remove-Item Env:IDENTITY_TEST_BROWSER -ErrorAction SilentlyContinue` to return
to the default. Logs and failure screenshots are in `artifacts/identity-e2e/`.

### Page recovery, account and admin dashboard: twenty workflows

Run directly, without starting Vite separately:

```powershell
npm.cmd run test:e2e:pages
```

These tests cover 404, 4xx/5xx backgrounds, missing booking steps, preserved Movie
selection, invalid checkout seats and mobile recovery. No database is required.
The runner also checks customer account workflows and the ADMIN-only dashboard,
including direct-URL denial for other roles, session recovery, charts, search,
period changes, CSV export and mobile navigation. These UI suites mock their APIs;
dashboard server authorization is tested separately as described in
[Admin dashboard](../design/admin-dashboard.md). Set `PAGE_TEST_SUITES` to a
comma-separated subset of `page-recovery,account,admin-dashboard` to select suites.
The runner starts its own Vite server on an available loopback port, sets the
test target to that server, and closes it after the tests. It does not use a
frontend URL inherited from another terminal or depend on port 5173 being free.
Failure screenshots are saved under `artifacts/page-recovery-e2e/`.
The page fixture mocks the header's session lookup as an anonymous 401 response;
it does not call the Identity backend. Session/authentication tests remain in
the separate Identity suite.

To see the browser:

```powershell
$env:PAGE_TEST_BROWSER = 'chrome'
npm.cmd run test:e2e:pages
```

Return to headless:

```powershell
Remove-Item Env:PAGE_TEST_BROWSER -ErrorAction SilentlyContinue
npm.cmd run test:e2e:pages
```

`PAGE_TEST_BROWSER` only controls page recovery. `IDENTITY_TEST_BROWSER` controls
Identity and the browser connection check. These PowerShell environment changes
apply to the current terminal session.

To target a frontend you have already started and pass other TestCafe CLI options,
use the project wrapper. Set `FRONTEND_URL` if its URL differs from the default
`http://127.0.0.1:5173`:

```powershell
node tests/test-data/run-testcafe.mjs chrome tests/e2e/testcafe/page-recovery.test.js --hostname 127.0.0.1 --disable-native-automation
```

### BrowserConnectionError / E1063

On this Windows setup, an interrupted TestCafe run left Chrome holding a temporary
profile. TestCafe reused that unlocked directory, and Chrome forwarded the new
launch to the old process instead of connecting to the current test server.
The project runners isolate temporary directories per invocation to prevent this.
Increasing the initialization timeout alone does not fix a reused profile.

Prefer the commands above over invoking `testcafe.cmd` directly. They do not close
personal Chrome windows or delete existing browser profiles. If startup still
fails, run `npm.cmd run test:e2e:browser` first to isolate the browser problem from
backend/database setup.
# G1 settings test environment

Create a dedicated disposable PostgreSQL 17 container, separate from Identity and
development databases:

```powershell
docker run --name movie-ticket-g1-tests -e POSTGRES_USER=g1_tests -e POSTGRES_PASSWORD=g1_tests_local_only -e POSTGRES_DB=g1_tests -p 127.0.0.1:15433:5432 -d postgres:17-alpine
$env:G1_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:15433/g1_tests'
Push-Location backend
.\mvnw.cmd '-Dtest=BookingSettings*Tests' test
Pop-Location
$env:PAGE_TEST_SUITES = 'booking-settings,admin-settings,page-recovery'
npm.cmd run test:e2e:pages
node tests/test-data/check-database-alignment.mjs
node tests/test-data/build-database-schema.mjs --check
```

For a browser test against the real backend, build the JAR, then run the dedicated
runner (same PostgreSQL container, separate `g1_browser_tests` database):

```powershell
Push-Location backend
.\mvnw.cmd -DskipTests package
Pop-Location
node tests/test-data/run-g1-settings-e2e.mjs
```

The runner installs the generated target only into an empty disposable database,
requires V6 on reuse, seeds one synthetic Admin, starts/cleans up loopback Java/Vite
processes and runs Chrome headless. It sends no mail and calls no payment provider.
It does not modify a development/deployed database or the native `g1_tests` schema.

The credentials above are for local synthetic test data only. Native settings test
classes run only with the exact loopback URL and recreate only that test schema.
Without it they are skipped; a skip is not a pass. The UI suite mocks HTTP; the
native HTTP integration test uses real Spring Security/services/JDBC. Logs and
screenshots remain ignored. See `tests/traceability/g1-settings.md` for scope.

## G2 Identity native and UI regression

Use only the isolated `movie-ticket-identity-tests` PostgreSQL container. Create
`g2_tests` once alongside the existing `identity_tests` database:

```powershell
docker start movie-ticket-identity-tests
docker exec movie-ticket-identity-tests psql -U identity_tests -d identity_tests -c "create database g2_tests"
$env:G2_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:15432/g2_tests'
$env:TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:15432/identity_tests'
$env:TEST_DB_USER = 'identity_tests'
$env:TEST_DB_PASSWORD = 'identity_tests_local_only'
Push-Location backend
.\mvnw.cmd '-DargLine=-Duser.timezone=UTC' '-Dtest=EmailChanges*Tests,Identity*Tests,GoogleReturnNavigationTests,ResendIdentityMailTests' package
Pop-Location
$env:PAGE_TEST_SUITES = 'account,email-change,account-session'
npm.cmd run test:e2e:pages
npm.cmd run test:e2e:identity
Remove-Item Env:PAGE_TEST_SUITES
```

Skip `create database` on reuse. EmailChangesIntegrationTests initializes V1-V7 only
when `g2_tests` has no application schema, and requires the V7 table on reuse. It
truncates synthetic data only in that exact guarded test database. Legacy Identity
integration uses its separate V1/V2 fixture plus reset-revocation storage. Browser
integration uses a third database, so native fixture resets cannot affect it.
UTC avoids the unsupported Java `Asia/Saigon` alias in the Alpine test server;
business deadlines remain authoritative server instants. [G2 mapping](../../tests/traceability/g2-identity.md)
separates native/clock checks, mocked UI, local provider fixtures and live Not Run.

## G5 Booking verification (2026-11-28)

Run `node tests/test-data/run-g5-checks.mjs --backend-only` for native HTTP/SQL/
concurrency tests, `--unit-regression` for backend unit/security checks, then
`node tests/test-data/run-g5-e2e.mjs` for real-backend TestCafe. These require Java21,
the existing local `movie-ticket-g1-tests` Docker container on 127.0.0.1:15433,
and headless Chrome (or PAGE_TEST_BROWSER). They use only fixed disposable
`g5_tests` / `g5_browser_tests`, never .env database targets. New empty DBs install
the generated V1–V11 target; existing browser DBs must already contain prerequisites.
Package the backend before running browser checks; avoid rebuilding its JAR while
the browser runner is using it. Evidence is in ignored `artifacts/g5-e2e/`.
See [G5 report](../reports/g5-implementation.md) for results and G6 limits.
