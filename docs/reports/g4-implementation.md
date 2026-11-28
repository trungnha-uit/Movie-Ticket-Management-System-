# G4 implementation — 2026-11-28

Scope: SRS ID10/BM11/QD25-27/UC22, business rules 5-14, ADR0008/0016
and ADR0020. Consulted CONTEXT, approved software structure, alignment plan,
related scheduling/booking/payment requirements, test cases and traceability.
Affected modules: Scheduling, owning Catalog/Venue/Booking/Payment contracts,
Admin UI and database guards. No additional business states are introduced.

## Delivered checklist items

1. `c21ddad`: real Admin create/edit/remove, hierarchy, exact VND prices and
   Vietnam time, captured settings/buffer, optimistic versions, inventory and UI.
2. `c23c5ae`: retained-buffer application overlap checks, detailed conflicts and
   independent PostgreSQL exclusion verification, including concurrent creation.
3. QD27: exclusive Scheduling mutation gate and shared Booking/Payment write gate;
   confirmed purchases, live HELD inventory and unresolved attempts block mutation.
   Guards cover API edits, logical removal, direct UPDATE and DELETE. Immutable
   screening revisions prevent expired holds from starting payment or confirming
   against an amended screening. Admin Booking history retains the agreed Movie.
   Generated Movie/Hall reference columns preserve mandatory historical links.
4. Public Movie/Location/Cinema/Vietnam-date query and real-ID detail API, with
   Booking-owned aggregate inventory. Active published upcoming screenings only;
   all-BOOKED Sold Out stays visible/disabled, all-HELD is temporary. Movie details
   offer real filters, pagination, refresh and recovery; real-ID handoff never
   falls back to demo seats and cannot claim a reservation before G5.

HELD expiry alone permits an eligible edit only when no unresolved payment remains.
FAILED does not itself release a live hold. CREATED/PENDING/UNKNOWN retain blocks.
Payment evidence after expiry remains recordable; a changed screening cannot be
fulfilled by promoting the old Booking. G6 still owns reconciliation/reversal.

## Verification

Evidence is generated under ignored `artifacts/g4-e2e/`.

- `node tests/test-data/check-database-alignment.mjs`: 62 checks pass; all V1-V11
  install on an empty target, 45 tables have RLS, historical financial/refund rules
  and populated legacy upgrade checks pass. No live database/provider is contacted.
- `node tests/test-data/build-database-schema.mjs --check`: generated target matches.
- Populated native V9-to-V10 rehearsal: all 43 original table fingerprints unchanged,
  one legal confirmed purchase receives explicit G4_BASELINE references. Manifest:
  `v10-upgrade-g4_tests.json` and `v10-upgrade-g4_browser_tests.json`. Native V11
  upgrades add required historical references in both disposable databases.
- `node tests/test-data/run-g4-checks.mjs`: 16 tests pass (8 HTTP/native integration,
  6 independent-connection persistence, 2 Admin Booking contract unit tests), backend
  package succeeds, and 2 real-backend TestCafe workflows pass. See `maven.log`
  and `testcafe-results.json`. Browser cases cover Admin CRUD and overlap correction;
  purchase protection/races use native transactions, not browser simulations.
- `node tests/test-data/run-g4-checks.mjs --unit-regression`: 166 unit/security
  tests pass, zero skipped, and backend package succeeds (`unit-regression.log`).
- Frontend lint/build passed with item 2; item 3 changes no frontend production code.

Native race checks observe `pg_blocking_pids` using independent transactions for
both acquisition orders. A waiting hold captures the committed edited revision.
The stale-clock test crosses an actual one-minute hold deadline and verifies that
an earlier transaction timestamp cannot start a new attempt. This is correctness
evidence, not a performance measurement. Direct repeatable-read mutations reject
stale protection checks; immutable snapshots and historical Movie FKs are verified.

## Item 4 verification

The final native run has 19 passing tests: 11 HTTP/native integration, 6 native
persistence and 2 Admin Booking contract tests. New cases verify anonymous reads,
Vietnam midnight inclusive/next-midnight exclusive, stable pagination, venue and
publication filters, malformed queries, archived Movies, hidden started/draft/
removed details, read-only inventory, real IDs and absent buyer data. See `maven.log`.

`--ui-regression` passes 32 TestCafe checks, including new query failure/retry and
pagination/filter reset checks with mocked transport. These do not claim backend
transaction verification. Frontend lint and production build pass; Vite emits its
bundle-size advisory. OpenAPI generation/check passes (58 operations), marking only
implemented Scheduling operations `implemented-g4`; G5 seat APIs remain pending.

`node tests/test-data/run-g4-e2e.mjs` passes all 4 real-backend TestCafe workflows:
the two Admin cases and two new public real-ID cases. Fixtures make real synthetic
HELD and verified FAKE/TEST confirmed purchases through active constraints; they
do not mock availability or disable triggers. The public workflow checks Vietnam
midnight display, filters, all-BOOKED/all-HELD display and disabled navigation,
real-ID detail reload, empty-date filters and missing-ID recovery. Evidence is
`testcafe-results.json`. Fixture email/snapshot errors and a TestCafe ClientFunction
compatibility error were corrected before this final passing run. The runner now
propagates setup/browser failures with a nonzero exit code and defaults to JDK21.

The final `--unit-regression` run passes 166 tests with no skips and packages
successfully (`unit-regression.log`). `build-database-schema.mjs --check` confirms
the unchanged V1-V11 target; item 4 introduces no new database migration.

## Remaining scope and rollout

The owner resumed after the item 3 pause to deliver item 4. Public query and
availability now implement G4-08/09; seat acquisition/expiry workers and the full
Customer purchase workflow remain G5/G6. Until authoritative release, overdue HELD
rows remain temporarily unavailable. Real-ID selection currently displays actual
screening details with an explicit unavailable-booking message, without a demo
reservation or payment link. Runtime contracts are in docs/design/g4-scheduling.md.

No live Supabase deployment, real provider validation, load measurement or backup
recovery claim. Inspect the actual installed schema and rehearse an upgrade with
backup before applying subsequent V9/V10/V11 migrations as appropriate. Preserve
applied V1-V9 sources; current_db.sql is exclusively an empty-database target.
