# Software Structure Plan

Status: approved

Live schema update 2026-11-30: V6–V13 were applied as Supabase migration
20261130093955 after native encrypted backup, restore and rollback rehearsal;
45 application tables have RLS and all 42 original-table fingerprints match.
See [deployment record](../database/supabase-deployment-2026-11-30.md).
Earlier delivery-time "not a live rollout" notes below retain historical context.

G10 application delivery: Booking owns Admin reporting views, external inputs,
recognition and closing. Payment supplies immutable verified money sources and
Tickets supplies accepted admissions. The Admin Reports route uses the existing
workspace and exports the same versioned view as XLSX. See the
[reporting contract](g10-reporting.md).

G9 application delivery: Booking owns the Customer request and review workflow.
Payment prepares and reconciles one durable approved reversal per request.
Verified evidence and the V4 rights transition finalize together. See the
[refund runtime contract](g9-customer-refunds.md).

G8 application delivery: Staff works within the assigned Cinema to create
Counter Bookings, collect cash or reconcile an electronic transfer, and print
the original Ticket. Whole-group entry is a separate audited action. See the
[counter runtime contract](g8-counter-sales.md).

G7 application delivery: My Tickets uses server time and refund-aware admission
rights. The Staff workspace lists Showtime choices for its assigned Cinema and
separates QR preview from atomic check-in. V14 stores the accepted check-in
allowance for replay. See the [G7 contract](g7-ticket-validation.md).

G6 application delivery 2026-11-30: Booking composes durable Payment Attempts,
verified outcomes, atomic purchase/seat/Ticket confirmation and late-capture
resolution through module contracts. Payment owns immutable quotes, external
adapters/evidence, collection/refund facts and reversal intent; Tickets issues one
encrypted recoverable QR. The real checkout uses enabled server methods and
captured seat-only totals. V12/V13 are subsequent migrations, not a live rollout.
See [runtime contract](g6-payments.md), [delivery](../reports/g6-implementation.md)
and [traceability](../../tests/traceability/g6-payments.md). Fake workflows and
SePay code extraction have separate evidence. The owner deferred PayPal and
SePay localhost-webhook smoke; no complete provider E2E acceptance is claimed.

G5 application delivery 2026-11-28: Booking now owns real physical-seat reads,
atomic all-seat acquisition/replay, captured-price/policy/deadline responses and
scheduled expiry/owned explicit end. Scheduling and Venue supply narrow purchase
gate/seat-label contracts; Payment supplies release safety. Real-ID selection and
owned Booking checkout recover from reload/transport uncertainty without demo
authority. See [runtime contract](g5-booking.md) and [evidence](../reports/g5-implementation.md).
Uncertain electronic payments stay protected for G6 provider reconciliation.

G4 application delivery 2026-11-28: Scheduling owns Admin Showtime management
and public Movie/Location/Cinema/Vietnam-date queries. Booking exposes read-only
ScreeningAvailability; public composition runs in a coherent transaction and
returns no buyer identities. Real-ID navigation cannot acquire a demo hold.
QD27 and captured-screening protection follow ADR0020 and V9-V11. See
[runtime contract](g4-scheduling.md); seat acquisition/payment remain G5/G6.

G3 application delivery 2026-11-28: Catalog supports metadata edit/archive and
public active search/genre/details; discovery/list/details read the backend.
Venue owns `/admin/venues`, hierarchy and predefined-seat materialization APIs.
Location Movie filtering composes Venue and Scheduling contracts. See
[runtime contract](g3-catalog-venue.md) and [traceability](../../tests/traceability/g3-catalog-venue.md).
Existing persistence guards/snapshots are retained; G4-G11 remain separate.

G2 application delivery 2026-11-25: Identity enforces Customer-only profile/recovery
and exposes the three verified-email-change operations with V7 retry results.
Customer Profile includes explicit Google linking and email verification; provisioned
roles retain password workspace access. [G2 delivery](../reports/g2-implementation.md)
and [case/layer mapping](../../tests/traceability/g2-identity.md) record isolated
verification and live rollout/provider limits. No module ownership changes.

G1 application delivery 2026-11-19: Booking owns the implemented `BookingSettings`
contract and Admin GET/PUT `/api/v1/admin/settings`, with strict positive-int32
values, CSRF, immutable version audit and optimistic conflict handling. The shared
Admin layout now includes `/admin/settings`. Public GET `/api/v1/booking/settings`
supplies selection guidance without audit identity; demo navigation still does not
acquire real holds. V3/V4 snapshot/count functions are reused, V6 adds finite-time
checks, and native two-session tests verify creation/publication ordering. See
[settings design](booking-settings.md) and [delivery evidence](../reports/g1-implementation.md).
Earlier G1 pending notes below are decision-time context; G4–G9 workflow integration
and live V6 rollout remain separate.

Live persistence update 2026-11-17: [deployment report](../database/supabase-deployment-2026-11-17.md)
records atomic V3–V5 application as Supabase migration 20261117152331, 42 RLS-enabled
tables and unchanged original-column fingerprints for all 22 baseline tables. Earlier
delivery-time notes below do not override this live status; application/provider/
operational integration remains separate.

Database implementation update 2026-11-17: V3–V5 extend the unchanged V1/V2 baseline
to a 42-table SRS-aligned target, with 53 isolated PostgreSQL checks including a
populated upgrade. [Database guide](../database/README.md) is the current delivery
status; older per-decision pending notes below retain their decision-time context.
Public backend contracts/UI/provider adapters and operational jobs remain pending;
SQL functions/constraints do not grant application actors infrastructure access or
replace provider authentication. Live deployment and native read/guard checks are recorded in the deployment report above.

## Purpose

This document defines the software structure for the Online Movie Ticket Booking project before application implementation begins. The system is a web application designed for browser-based workflows and TestCafe acceptance tests.

## Architectural decision

The system uses a modular monolith:

```text
One React + TypeScript frontend
        ↓ REST/JSON API
One Spring Boot backend
        ↓
One PostgreSQL database
```

The backend is one deployable application. Its business behavior is divided into modules; the modules are not separate services or separate servers.

The existing `frontend/MainWindow.xaml` placeholder is not part of the target web application and will be replaced by the React frontend during implementation.

## Repository structure

```text
frontend/
├── src/
│   ├── app/
│   ├── api/
│   ├── routes/
│   ├── shared/
│   └── features/
│       ├── identity/
│       ├── catalog/
│       ├── venue/
│       ├── scheduling/
│       ├── booking/
│       ├── payment/
│       ├── tickets/
│       └── ticket-validation/
└── tests/

backend/
├── src/
│   ├── main/
│   │   ├── java/.../
│   │   │   ├── shared/
│   │   │   └── modules/
│   │   │       ├── identity/
│   │   │       ├── catalog/
│   │   │       ├── venue/
│   │   │       ├── scheduling/
│   │   │       ├── booking/
│   │   │       ├── payment/
│   │   │       ├── tickets/
│   │   │       └── ticketvalidation/
│   │   └── resources/
│   │       ├── db/migration/
│   │       ├── application-dev.yml
│   │       ├── application-test.yml
│   │       └── application-prod.yml
│   └── test/
└── pom.xml

tests/
├── test-cases/
├── e2e/testcafe/
├── test-data/
└── traceability/
```

## Frontend styling

The React frontend uses Tailwind CSS 4 with the `@tailwindcss/vite` plugin. Components declare presentation, responsive layouts, and interactive states with utility classes in TSX. `frontend/src/index.css` imports Tailwind's theme and utilities and retains only global browser defaults, accessibility rules, and shared animation keyframes. Preflight is omitted to preserve the existing browser defaults during the migration. Existing semantic class names remain as state and TestCafe selector hooks.

## Frontend routing

React Router provides browser routing. `frontend/src/routes/app-routes.tsx` defines page routes, and `frontend/src/main.tsx` mounts them inside `BrowserRouter`. Identity owns a shared account layout with nested login, registration, and password-reset routes rendered through `<Outlet />`. Internal account links use React Router `Link` to preserve the layout during navigation. Deployment must serve the frontend entry document for direct browser requests to frontend page routes while keeping `/api/v1/` requests routed to the backend.

Frontend recovery screens live in `frontend/src/shared/`. Unknown page URLs render a 404 screen; `/error/:status` supports 400–599 with the supplied cinema-stage background for 4xx and maintenance background for 5xx. `/404` and `/500` are direct preview routes. A React error boundary renders the 500 screen for rendering failures and resets its error state on navigation while preserving layouts during normal route changes. These are frontend screens; they do not set the HTTP status returned by the hosting server or replace endpoint-specific form validation.

Opening showtimes without a Movie, seats without a valid Showtime, or checkout without a valid seat selection displays a booking recovery card with the required next step. It preserves a valid Movie and Showtime when linking back, removes invalid seat selections, and never creates a Seat Hold or Payment Attempt. An unknown Movie on the showtime page renders 404.

## Backend module structure

The ADMIN-only workspace retains its original sidebar with Overview, Movie, User
and Booking. `/admin` and `/admin/dashboard` show Overview; `/admin/movies`,
`/admin/users` and `/admin/bookings` render child pages through the shared layout's `<Outlet />`.
Section links preserve the sidebar/header without reloading the document.
An account-scoped in-memory store prefetches default Overview/Movie/User/Booking responses
after authorization, shares pending reads and revalidates cached views in the
background. It clears on leaving Admin or API access denial, and patches cached
account status after successful updates. See the Admin design for limits.
Identity owns account listing and status changes; Booking composes the all-date
Booking list through Identity, Catalog and Scheduling application contracts.
All `/api/v1/admin/**` endpoints require server-side ADMIN authorization and mutations
require CSRF. Overview uses `/api/v1/admin/dashboard`.
See [Admin workspace](admin-dashboard.md) for contracts, migration and verification.
Catalog owns the Movie list/create endpoint `/api/v1/admin/movies` and the child
page `/admin/movies`. Creation is ADMIN-only, CSRF-protected, uses existing V1
Catalog tables and invalidates the frontend Movie/report cache.
See [Admin Movie creation](admin-movies.md).
Catalog also owns ADMIN/CSRF-protected multipart poster uploads at
`/api/v1/admin/movies/posters`. `MoviePosters.Storage` separates validation from the
Supabase Storage adapter; elevated Storage keys remain in the backend. Uploaded
public URLs use the existing Movie poster field, while arbitrary external poster
URLs remain supported. See [ADR 0007](../adr/0007-catalog-poster-storage.md).

Each business module follows the same internal structure:

```text
module/
├── api/
├── application/
├── domain/
├── infrastructure/
└── tests/
```

- `api/` contains REST controllers and request/response models.
- `application/` contains use cases and transaction orchestration.
- `domain/` contains entities, value objects, and business rules.
- `infrastructure/` contains database repositories and external adapters.
- `tests/` contains module-focused unit and integration tests.

## Business modules

| Module | Owns |
|---|---|
| Identity | Accounts, authentication, email verification, roles, and profile changes |
| Catalog | Movies, search, filtering, active catalog, and archival rules |
| Venue | Locations, cinemas, halls, layouts, seats, and per-Cinema check-in window configuration |
| Scheduling | Showtimes, overlap validation, buffer validation, and showtime removal rules |
| Booking | Seat selection, atomic seat holds, expiration, and booking state |
| Payment | Payment attempts, retries, provider adapters, idempotency, and reconciliation |
| Tickets | One confirmed Ticket/QR per Booking, cumulative admitted count, upcoming tickets, and recent history |
| Ticket Validation | Staff scanning, showtime checks, group check-in requests, and validation audit records |

## Dependency and data rules

G0 ownership design (2026-11-18): [ADR 0018](../adr/0018-g0-application-contract-ownership.md)
and [application contracts](g0-application-contracts.md) place settings, refund/counter
orchestration and reporting composition in Booking. Identity owns Staff assignments,
Payment verified money/budget/source facts, and Tickets admission rights. Reporting's
inputs/allocations/snapshots are Booking-owned; no business logic moves to `shared`.
This settles the ownership tasks below; API/UI integration remains G1–G11.

### Booking and Scheduling configuration target

[ADR 0008](../adr/0008-versioned-booking-scheduling-settings.md), accepted on 2026-11-16, replaces fixed seat/hold/buffer rules with Admin-managed system-wide settings initialized to 10 seats, 10 minutes and 15 minutes. Booking owns the captured seat limit/hold duration/deadline on its records; Scheduling owns the captured buffer on its Showtimes. Configuration changes affect newly created records only. Showtime edits and payment retries preserve the captured settings. Tickets/Validation enforce purchased admission allowances independently of later configuration updates. Cinema check-in windows remain owned by Venue and configured per Cinema.

G1 must define configuration ownership/public contracts and persistence of versions/captured values while preserving module boundaries. This decision updates the approved target, not the current implementation: the SQL/demo still use fixed values, and API/UI/database work remains pending. D09 [ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md) supplies positive-integer validation without business ceilings, captured refund duration and cutoff/transition rules.

### Customer refund target

[ADR 0009](../adr/0009-customer-refund-approval.md), accepted on 2026-11-16, authorizes full/partial Customer refund requests with Admin review. Admin only handles Customer-originated requests in this workflow; system-required Payment reversals remain separate. Submission/approval does not establish verified refund completion. Booking supplies ownership/purchase and seat-right contracts, Payment owns provider/refund execution and captured/refunded/reserved amounts, Tickets supplies Ticket/admission contracts, and Ticket Validation respects applicable blocks through those contracts. G9 must define the orchestration and transaction boundaries without cross-module repository access.

This is a documentation target, not an implemented refund workflow. D05 is resolved
by [ADR 0012](../adr/0012-refund-completion-seat-release.md), accepted 2026-11-17:
Customer-requested seat release requires approval and verified refund success.
Payment's completion/accounting record, Tickets' revocation of the corresponding
original rights and Booking's release of exactly those seats must commit together
through application contracts. Provider money movement remains external; local
persistence failure triggers reconciliation/idempotent completion of the same
operation, not another refund command. Uncertain results retain blocks/budget;
safe unsuccessful closure removes only that request's restrictions/reservation,
leaving seats BOOKED for the original purchase. D06 is resolved by
[ADR 0013](../adr/0013-refund-admission-eligibility-and-counts.md): new requests
require zero actual admissions; valid pre-entry requests remain processable while
unblocked rights are used. Tickets exposes authoritative usable rights
`E=N-A-R-B` via its contract, coordinating refund block/completion data through
module contracts. Creation, check-in and refund resolution must serialize the
first-entry eligibility check and preserve nonnegative counts without counting a
seat twice. Temporary exhaustion by blocked rights is not USED/permanent lock;
full refund is not fabricated entry. G7/G9 must update readers, preview, check-in
and persistence together; Staff still confirms counts, not admitted-seat IDs.
D09 policy/version follows ADR 0016. Preserve history; refund/cancellation email remains deferred.

### Counter-sale target

[ADR 0010](../adr/0010-counter-bookings-cash-and-staff-cinema.md), accepted on 2026-11-17, authorizes Staff-assisted sales without Customer accounts, using cash receipts or verified bank transfers. Admin assigns each Staff member one Cinema. Counter creation/cash confirmation/printing enforce that current assignment at the backend. Identity must expose the authenticated Staff identity and assignment through a public contract; Venue/Scheduling provide valid Cinema/Showtime data; Booking owns channel/buyer/seat acquisition, Payment owns cash evidence and electronic payment handling, Tickets owns issuance/print data, and Ticket Validation owns the separate admission workflow. G8 must design the concrete contracts/persistence without cross-module repository access.

New Counter Bookings require a published Showtime and server time inside its Cinema's inclusive check-in window, including the post-start interval. Booking uses the captured settings from ADR 0008. No fake Customer or fake provider callback may be used to satisfy old SQL constraints. One paid Booking yields one Ticket/QR; reprinting consumes no admissions and the present group is admitted through a separate audited confirmation. G8 integrates the assignment, payment and ticket paths through the [counter runtime contract](g8-counter-sales.md). Online purchasing/My Tickets and unresolved refund decisions retain their own rules.

### Identity self-service role target

[ADR 0011](../adr/0011-customer-profile-and-password-reset-roles.md), accepted on
2026-11-17, restricts self-service profile editing and Forgot password to Customer.
Identity rejects Admin/Staff profile mutations and recovery request/redemption
eligibility, including previously issued Admin reset tokens. The UI removes their
Edit profile action/form while retaining authorized workspace navigation and session
identity display. This supersedes the former all-role editing design and the
2026-10-25 Admin reset exception. Existing code/tests still permit those operations;
G2 must align application/security/UI and test expectations. Customer verification,
one-time 30-minute recovery, Google first-password support and session revocation
remain unchanged. This decision adds no administrative password-provisioning feature.

### Reporting and purchase-price target

[ADR 0014](../adr/0014-reporting-scope-and-price-sources.md), accepted 2026-11-17,
places BM22/BM23 Admin revenue/profit reports in scope, with documented external
concession-revenue and cost inputs by Cinema/period. G10 must define ownership,
input/source history/completeness/report-version storage and public contracts.
Ticket receipts/payments/refunds remain owned by their business modules; manual
external input is not a second source for application purchase transactions.
No inventory/payroll/full-accounting subsystem is introduced. Missing required
inputs do not become zero; incomplete profit reports cannot be finalized.

Actual online/counter Booking totals contain only captured seat prices; no demo
extras or service fee is charged or refunded. G6/G8/G9 must enforce consistent
server-authoritative prices and historical seat-refund amounts. The current demo
still adds extras/fee, and current dashboard is not BM23. Accepted D08
[ADR 0015](../adr/0015-reporting-recognition-and-closing.md) uses provider occurrence
time for BM22 (server cash receipt time), Showtime month for BM23 ticket net,
and occurrence/incurred month for external net B/costs. Reports use original VND,
Vietnam calendar periods and exclude test/demo sources. Popularity sums accepted
admissions by check-in time. G10 remains pending.

Source modules expose verified facts, source/verification times, operation identity,
environment and Showtime/Cinema context through public contracts. Reporting owns
external inputs, recognition/adjustment history and immutable closed snapshots;
it does not access other modules' repositories or rewrite transactions. Admin closes
only ended complete months with no known related unresolved monetary operations.
Late evidence updates an open source period, or becomes one referenced adjustment
in the next open period if the source period is closed. Preserve cutoff/version,
source trace and actor/time; view/export does not mutate source transactions.

1. A module may call another module only through a public application interface.
2. A module must not directly access another module's repositories or tables.
3. The `shared/` area is limited to cross-cutting concerns such as security, errors, time, and identifiers. It must not contain business rules.
4. The system uses one PostgreSQL database, with logical table ownership assigned to modules.
5. Database changes are versioned through Flyway migrations.
   The initial Supabase/PostgreSQL schema is [V1](../../backend/src/main/resources/db/migration/V1__movie_ticket_schema.sql), with application tables in `movie_app`; see [migration instructions](../../backend/src/main/resources/db/migration/README.md). It is written for review and has not been applied. Supabase hosts PostgreSQL while Spring Boot continues to own authentication and authorization.
6. REST endpoints are versioned under `/api/v1/`.
7. Spring Boot owns the OpenAPI contract consumed by the React frontend and test clients.

Tickets owns the cumulative actual admitted count and enforces atomic, idempotent consumption through its public application interface. Ticket Validation confirms the actual group count and records each accepted check-in consistently with that update. Refund-aware usable rights and USED/blocked/refunded distinctions follow [ADR 0013](../adr/0013-refund-admission-eligibility-and-counts.md); no-refund group behavior remains [ADR 0003](../adr/0003-booking-qr-group-check-in.md). Neither refund processing nor a temporary zero count creates an admission audit.

Check-in opening and closing offsets belong to each Cinema and are entered by Admin; both are relative to Showtime start. Ticket Validation obtains those settings through the Venue application contract and enforces them using server time. The SQL check-in function also enforces the same time window at the persistence boundary.

Browser authentication continues to use HTTP-only secure session cookies as approved in ADR 0002. The current database design excludes PostgreSQL session tables; the current backend stores sessions in its application instance. Login session lifetime and Booking seat-hold expiration are separate concerns.

Identity currently persists accounts, provider links, verification challenges and reset tokens through JDBC inside its own module. Application services own transaction boundaries; all other modules obtain identity through public application contracts. Security configuration and Google adapters live in Identity infrastructure. Sessions are held in the backend instance; restart/redeploy requires sign-in again. Vercel and local Vite proxy REST and OAuth routes through the frontend origin. See [Identity setup](identity.md) and [ADR 0006](../adr/0006-google-verified-customer-identity.md).

Identity owns an `IdentityMail` application contract with a default Resend HTTPS
adapter and an explicitly configured SMTP alternative. Credentials and sender
configuration stay in the backend. The frontend defaults to the same-origin
Identity API, restores account display from the server session and signs out
through the CSRF-protected backend endpoint.

The signed-in account page combines Identity profile editing with the Tickets
read API. Tickets obtains Booking ownership, Scheduling times and Venue check-in
settings through public application contracts; see [Customer account](customer-account.md).

### D09 persistence and workspace targets

[ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md) initializes
system-wide refund advance notice to 180 minutes, captured/versioned at successful
hold creation. Legacy missing snapshots get a one-time 180-minute transition with
migration provenance; preserve existing snapshots. Positive-integer settings have
no business ceilings; G1 must define representable technical ranges and checked
time arithmetic consistently. Strict pre-cutoff refund creation is atomic against
check-in/budget reservation; existing requests continue after cutoff under D05/D06.
The Customer cutoff does not constrain system-required Payment reversals.

Tickets' normal recent-history reader changes from issuance age to Showtime start
plus 30×24h inclusive, retaining upcoming/open-window Tickets without purchase-age
filtering. G7 must align its API/UI/tests without deleting historical data or
confusing visibility with admission. Workspace navigation uses child routes under
/admin and /staff, preserving existing Admin URLs, with new /admin/showtimes,
/admin/settings and /staff/bookings, /staff/checkin, /staff/create-booking. No root
workspace aliases; server role/Cinema authorization remains mandatory. These are
pending implementation targets, tested by planned SRH-01–18, not existing features.

### D10 backup and archive boundaries

[ADR 0017](../adr/0017-backup-and-long-term-transaction-retention.md) approves weekly
full backups (RPO ≤7 days/RTO ≤24h), 8 weekly/12 monthly verified copies and indefinite
long-term archive retention. No daily backup is required. G11 must establish actual
jobs, operators, storage, independent key recovery, alerting and measured restore.

Retention orchestration obtains coherent completed transaction facts/dependencies
through module contracts, never bypassing another module's repository ownership.
Last business activity and intentional detail/export access must both be strictly
older than one calendar year; future/active/unresolved data is excluded. Automated
aggregate/maintenance/backup reads do not renew access. Access metadata is separate
from source financial transactions: reading a report must not rewrite its ledger.

Encrypted external packages preserve original IDs/audit/snapshots, with searchable
primary indexes and dependency-safe resolution through source contracts. Verify a
complete isolated restore, then recheck concurrent version/access/activity before
removing primary details; preserve shared masters and SQL references. Admin all-date
search and historical reporting must not silently lose archived sources. Index-only
search does not grant direct storage rights. Admin requests details; the designated
operator supplies authorized read-only retrieval within 24h, without new admission,
resale, Ticket or closed-report mutations. Restore includes archive/key/config/asset
coverage and post-cutoff provider reconciliation before affected writes resume.
Physical schema, access tracking and transfer/recovery protocol remain G11 design;
[runbook](../setup/backup-and-long-term-retention.md) and BTR-01–20 are planned/Not Run.

## Runtime environments


Development, testing, and production use separate configuration profiles. Secrets and provider credentials are supplied through environment variables and are never committed.
Backend instances default to a Hikari pool of at most three connections, zero
minimum idle and a 60-second idle timeout to share the project's limited Supabase
session pool. Native Spring environment overrides remain supported. See the
[connection budget and Render recovery instructions](identity.md#database-connection-budget).

For local development, the Spring Boot dotenv integration may read the ignored repository-root `.env` file. Deployed environments supply real environment variables, which take precedence over `.env` values.

Automated tests that change data use an isolated test database. During initial setup, the context-load smoke test may use the project database already configured in the local `.env`, as approved for the current empty database. `TEST_DB_*` values take precedence when a separate test database is configured. The fake payment provider is used for development and automated tests; a real provider is enabled only in a controlled environment.

## Testing strategy

TestCafe is the primary acceptance-testing tool.

| Test level | Tool | Purpose |
|---|---|---|
| Browser acceptance/E2E | TestCafe | Verify complete customer, admin, and staff workflows |
| Backend unit | JUnit 5 + Mockito | Verify individual domain rules and use cases |
| Backend integration | Spring Boot Test | Verify REST, application, persistence, and test-database behavior |
| Frontend focused tests | Vitest + React Testing Library | Verify complex reusable components and frontend behavior |

TestCafe setup data is created through deterministic seed/setup helpers rather than manual UI actions. High-value flows include registration, role authorization, schedule conflicts, seat holds, concurrent reservations, payment outcomes, ticket history, and QR validation.

## Parallel development

Team members may work on modules simultaneously after agreeing on API contracts, application interfaces, error formats, authentication behavior, and test data conventions. Incomplete dependencies are replaced by mocks or fakes during development.

Integration follows the business dependency path:

```text
Identity + Catalog + Venue
          ↓
      Scheduling
          ↓
       Booking
          ↓
       Payment
          ↓
       Tickets
          ↓
 Ticket Validation
```

This is a development and integration order, not a requirement that the team finish one module before starting another.
