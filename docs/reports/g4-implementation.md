# G4 implementation through item 3 — 2026-11-28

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

## Remaining scope and rollout

Paused at the owner's request after committing item 3. **G4 item 4 remains Not Run**:
public Movie/Location/Cinema/day scheduling, true navigation IDs and Booking-owned
Sold Out versus temporary all-HELD availability. Public G0 target contracts remain
planned; the implemented Admin runtime contract is docs/design/g4-scheduling.md.

No live Supabase deployment, real provider validation, load measurement or backup
recovery claim. Inspect the actual installed schema and rehearse an upgrade with
backup before applying subsequent V9/V10/V11 migrations as appropriate. Preserve
applied V1-V9 sources; current_db.sql is exclusively an empty-database target.
