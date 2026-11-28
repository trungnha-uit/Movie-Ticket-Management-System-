# G3 Catalog and Venue delivery - 2026-11-28

All four G3 checklist items are implemented and verified locally. The work is
split into one commit per item: `745878f` Movie edit/archive, `326f856` real public
catalog, `7e8bf2d` Venue hierarchy, and the fourth delivery commit containing this
report, lifetime/window verification and V8 guards. No remote deployment is performed.

## Delivered behavior

1. Admin edits complete validated Movie metadata and archives without deleting
   historical records. A locked Movie and Scheduling contract/persistence guards
   protect future screenings, captured buffers and purchases. Conflicting duration
   edits roll back metadata, genres and timings together. Confirmed Ticket snapshots,
   QR bytes and FK relationships survive editing and archival at Showtime start.
2. Anonymous active catalog/search/genre/details use PostgreSQL-backed APIs.
   Discovery/list/details consume them, including empty/error/retry/404 states.
   Archived films disappear from normal catalog and detail URLs. Admin writes reload
   observed cached searches; the real browser test caught and verified this refresh
   correction. No fake screenings are assigned to a real Movie.
3. `/admin/venues` manages configured Location/Cinema/Hall records and predefined
   layout assignment. Materialization uses exactly the template's physical positions
   in the Hall transaction. Backend checks parent identity; invalid/missing/duplicate
   inputs cannot create partial hierarchies. Location catalog membership is composed
   through Venue and Scheduling contracts, without an independent availability flag.
4. Each Cinema requires its own nonnegative int32 whole-minute opening/closing
   offsets, including zero, with no global fallback. They remain independently editable
   after Hall layout locking. First Showtime use permanently locks the Hall, including
   DRAFT or REMOVED and after deletion of the last screening. API, physical-seat,
   template and lifetime-marker guards all preserve that meaning.

Existing create/poster contracts, Spring-owned sessions, ADMIN/CSRF authorization,
transaction snapshots and module ownership remain in place. Runtime payloads are
documented in [the contract](../design/g3-catalog-venue.md) and generated OpenAPI
as `implemented-g3`. Errors carry sanitized code/message/requestId and no-store.
The new Venue page loads separately to keep the initial frontend bundle under 500 kB.

## Persistence delivery

V8 fixes a concrete earlier rule violation: V3 preparation permitted inserting a
REMOVED Showtime for an already archived Movie, contrary to business rule 5.7.
The new insert guard rejects every new status after existing preparation, retaining
its lock order. Guard failure rolls back preparation effects, including the lifetime
Hall marker. Archive/duration guards now use current server time at invocation,
preserving past screening times when a transaction crosses the recorded start.

V1-V7 are unchanged. V8 adds no tables or row updates. Both populated native V7
test databases upgraded with identical before/after fingerprints for all **43**
application tables. Generated `current_db.sql` includes V1-V8 for empty databases;
it is never used as a live upgrade script. An inspected V7 installation needs V8
only; older installed bundles must follow the documented sequential migration path,
backup and rehearsal process. The task does not deploy V8 to Supabase.

## Actual verification

Windows 11, JDK 21.0.12.1, native PostgreSQL 17.12 in the existing local test
container, Chrome 158 headless and TestCafe. Native writes use only `g3_tests` and
`g3_browser_tests` on `127.0.0.1:15433`, with synthetic actors/templates/payments.
The real browser runner starts a separate Spring backend and Vite on loopback.

| Check | Result | Evidence / command |
|---|---|---|
| G3 focused backend suite/package | 37 passed, 0 failed/skipped: 13 HTTP integration, 7 native persistence, 17 existing Catalog unit/security | `node tests/test-data/run-g3-checks.mjs`; `artifacts/g3-e2e/maven.log` |
| Native concurrency | Both layout/first-use orderings and archive/new-screening contention passed; actual blocking observed with `pg_blocking_pids` | `G3PersistenceTests` |
| Real backend TestCafe | 3 passed: Movie create/edit/catalog/archive; hierarchy/materialization/rename; zero offsets and lifetime locked controls/backend rejection | `artifacts/g3-e2e/testcafe-results.json`, screenshots |
| Backend unit/security regression | 166 passed, 0 failed/skipped; excludes live-DB startup smoke and integration/persistence suites | `--unit-regression`; `artifacts/g3-e2e/unit-regression.log` |
| UI regression with mocked APIs | 30 passed: recovery, Admin Movie and dashboard | `--ui-regression`; `artifacts/g3-e2e/ui-results.json`, `ui-regression.log` |
| Admin cache regression | 10 passed, including observed-search refresh | `node tests/test-data/check-admin-prefetch.mjs` |
| SQL alignment | 59 passed, including V8, empty generated target and populated V1/V2 upgrade | `node tests/test-data/check-database-alignment.mjs`; `artifacts/schema-validation/results.json` |
| Populated native V8 upgrade | 43 unchanged table fingerprints in each database | `artifacts/g3-e2e/v8-upgrade-g3_tests.json`, `v8-upgrade-g3_browser_tests.json` |
| Generated targets | Schema V1-V8 and OpenAPI references/57 operation IDs/security declarations reproducible | Both builder scripts with `--check` |
| Frontend | Lint and production build passed; initial JS 494.20 kB, Venue chunk 9.45 kB | `npm.cmd run lint:frontend`, `npm.cmd run build:frontend` |

The 17 Catalog checks are included in the 166-check regression; do not sum
overlapping suites as unique tests. PGlite SQL results and mocked UI results do
not establish native concurrency or backend integration: those have separate
native/real-browser evidence above. Earlier failing fixture/assertion runs were
corrected; final executions are the reported results.

## Remaining scope and rollout limits

Approved production Location/Cinema/layout data must already be configured or
provisioned by the operator; tests create only clearly synthetic templates. This
feature assigns existing templates and does not invent a production seating plan.
No live deployment, live provider operation, load/p95 measurement or backup/restore
claim is made. G4 owns real public Showtime queries and scheduling administration;
G5-G11 own their respective transaction/provider/admission/reporting/operational
work. The real Movie detail page intentionally offers no fabricated seat purchase.

[Acceptance cases](../../tests/test-cases/g3-catalog-venue.md) and
[requirement mapping](../../tests/traceability/g3-catalog-venue.md) identify each
case group, responsible modules, transitions and executed layers.
