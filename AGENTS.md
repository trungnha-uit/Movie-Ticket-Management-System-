# AGENTS.md

Online Movie Ticket Booking is a web application: React/TypeScript frontend,
Spring Boot/Java 21 modular monolith, PostgreSQL on Supabase. TestCafe tests browser workflows.

## Required workflow

1. Read this file, [CONTEXT.md](CONTEXT.md), then the approved
   [architecture](docs/design/software-structure.md) before planning or changing the project.
2. Before changing behavior or tests, read the affected sections of the
   [detailed business rules](docs/requirements/business-rules.md), relevant requirements/design,
   [alignment plan](docs/planning/srs-alignment-plan.md), and [ADRs](docs/adr/).
3. Read relevant cases in `tests/test-cases/`, `tests/traceability/` and `tests/e2e/testcafe/`.
   Before implementation, state the consulted documents, affected modules, requirement,
   acceptance criteria, state transitions and verification needed.
4. Preserve historical Booking/Ticket meaning and required relationships. Do not add optional
   states or duplicate sources of truth that contradict the approved workflow.
5. Update affected documentation with approved changes; add domain terms to CONTEXT.md and
   hard-to-reverse decisions to an ADR. Report actual verification and remaining limitations.

The detailed business rules are a delegated part of this file and retain its authority.
Their original section numbers 2-21 are preserved. Read the relevant sections in full;
this file's summaries do not replace their conditions and exceptions.
Do not rely on conversation history alone.

Precedence: explicit project-owner decisions > this file and its delegated business rules >
approved ADRs and architecture > CONTEXT.md > other requirements/plans.
If documents or a request conflict with an existing rule, identify the exact conflict before
changing behavior. Explicit owner decisions authorize corresponding rule updates; unresolved
conflicts must be reported, not silently resolved.

## Where to read business rules

| Change | Required detailed reference |
|---|---|
| Accounts, Google/email verification, profiles, recovery, roles | Business rules section 2; ADR 0006 and 0011 |
| Movies, venues, layouts, schedules | Sections 5-7; ADR 0005, 0008 and 0016 |
| Holds, concurrency, payment attempts/results, online concessions | Sections 2 and 8-14; ADR 0008, 0016 and 0024 |
| Counter sales, cash, Staff assignment, printing | Section 2; ADR 0010 |
| Refunds, admissions, QR, ticket history | Sections 15-17; ADR 0003, 0009, 0012, 0013 and 0016 |
| Revenue/profit, report closing and adjustments | Section 2; ADR 0014 and 0015 |
| Security, routes, retention, backup, NFRs, testing, backlog | Sections 18-21; ADR 0016 and 0017 |

All section references above refer to [business-rules.md](docs/requirements/business-rules.md);
ADRs are in [docs/adr/](docs/adr/). Read linked feature designs and runbooks when affected.

## Core invariants

- Enforce authentication, roles, ownership and Staff-Cinema scope on the backend.
  Online buyers are verified Customers; counter buyers use the approved Staff exception.
  Only active Customers may self-edit permitted profile fields or use Forgot password.
  Verification/email changes preserve account identity and Booking/Ticket ownership.
- Seat acquisition is atomic and server-authoritative. Never steal another hold/Booking.
  Sold Out means all seats BOOKED, not HELD. Global settings start at 10/10/15/180
  (seat limit/hold minutes/buffer minutes/refund notice minutes), accept positive integers,
  and have no approved business upper bounds. Capture Booking settings at successful hold
  creation and Showtime buffer at creation; retries/edits retain snapshots and deadlines.
- Booking and Payment Attempt are separate. One active attempt per Booking; idempotency per
  attempt. Verify electronic results, references, immutable quoted amounts and currencies.
  FAILED retains the original hold; UNKNOWN requires reconciliation. Handle every result,
  timeout and late SUCCESS using sections 12-14; browser success is never proof of payment.
- One Ticket/QR per confirmed Booking. Admin reviews Customer refund requests. Release BOOKED
  seats only after approval, Admin confirmation of the actual manual transfer and consistent
  rights revocation. Unresolved legacy provider refunds retain blocks and refund-budget claims.
  Counter refunds are not authorized by the Customer refund decision.
- Immediately usable admissions E = purchased - admitted - refunded - blocked. Check-in is
  atomic/idempotent, counts actual people, and uses each Cinema's inclusive server-time window.
  Zero admissions caused only by pending refund blocks is not USED. No new refund after first
  entry; valid earlier requests continue. New requests require strict pre-cutoff server time.
- History uses Showtime start plus 30 x 24 hours, including the boundary, and preserves
  upcoming/open-window tickets. Hiding history never deletes transaction data.
- Hall layouts become immutable after any Showtime use. Reject schedule overlap using the
  preceding Showtime's captured buffer. Never remove a Showtime with confirmed bookings,
  archive a Movie with future Showtimes, or create Showtimes for archived Movies.
- Charge captured seat and eligible online concession prices. The service fee is zero. Reports use original VND
  and exclude test data. Closed reports are immutable; late evidence follows ADR 0015,
  with closed-period adjustments on the first day of the next open period.

## Architecture and data delivery

Use module public contracts; no cross-module repository access. Shared code is cross-cutting,
not shared business logic. Spring Boot owns Identity; do not introduce Supabase Auth or browser
DB privileges. Keep secrets server-side, hash passwords securely, use secure payment transport,
and never store raw payment credentials without an explicit reviewed requirement.
Movie availability by Location is derived from Showtimes. Preserve the configured venue
hierarchy and predefined layouts; do not invent dynamic Hall assignment.
Admin/Staff are provisioned, not publicly registered. Counter printing and check-in are separate.
Admin cannot arbitrarily cancel a confirmed purchase; system payment reconciliation is separate
from Customer refund requests.

Read the [database guide](docs/database/README.md) and
[deployment record](docs/database/supabase-deployment-2026-11-17.md) before DB work.
On 2026-11-17, project `leucrucxpewlycahddvt` installed V3-V5 atomically as migration
`20261117152331`: 42 RLS-enabled application tables, plus a private recovery point.
Inspect actual state and use subsequent migrations; absent individual V1-V5 history rows do
not authorize replaying installed scripts. Preserve applied migrations.
`docs/database/current_db.sql` is a generated empty-DB target, not a live dump or upgrade script;
regenerate via `tests/test-data/build-database-schema.mjs` when source migrations change.
SQL delivery does not complete API/UI/provider/operational integration; consult G1-G11 in the
alignment plan for remaining scope.

## Verification

Derive checks from acceptance criteria, including failure, boundary, authorization, replay
and concurrency cases. Use TestCafe for browser behavior; backend/isolated SQL checks must
verify transactions and constraints. Do not weaken rules to pass tests or claim a mocked
workflow proves provider/live behavior. See [test plan](docs/test/test-plan.md),
[test setup](docs/setup/running-tests.md) and [traceability](tests/traceability/README.md).
Keep generated evidence in ignored `artifacts/`. Performance targets (p95 seat availability
<=2 seconds, 50 concurrent sessions) and backup/recovery targets require measured evidence.
