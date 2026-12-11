**V18** introduces online concession snapshots, concession refunds, first-admission
pickup evidence and BM23 concession allocations. **V19** includes concessions in
the final refund quote in the capture currency. **V20** records Admin-confirmed
manual Customer transfers. The generated empty target includes V18 through V20.
The live installation record below remains at V17.

**Live update 2026-12-03:** project `leucrucxpewlycahddvt` has V1–V17 installed.
V14–V17 were applied atomically as migration **20261203092607**. All 45
original-table fingerprints matched and all application tables have RLS.
See [deployment record](supabase-deployment-2026-12-03.md). Preserve installed
migrations and use subsequent migrations for this project.

**Live update 2026-11-30:** project `leucrucxpewlycahddvt` now has V1–V13
installed, with V6–V13 applied atomically as migration **20261130093955**.
Native encrypted backup/application restore and exact-SQL rollback rehearsal
passed; all 42 original-table fingerprints are preserved and all 45 application
tables have RLS enabled. See [deployment record](supabase-deployment-2026-11-30.md).
Do not replay V1–V13 or run current_db.sql on this project. Subsequent paragraphs
retain delivery-time context; their earlier "not deployed" notes are superseded
by this deployment record.

G6 item 6, 2026-11-30: **V13** preserves original VND for a full system reversal
despite provider-currency rounding. It changes no existing financial facts; apply
after V12 inspection/rehearsal. Empty targets include V1–V13; no live rollout.

G6 item 2, 2026-11-30: **V12** adds durable dispatch/checkout evidence and
write-once provider references to Payment Attempts. Apply only after V11 inspection,
backup and rehearsal; V1–V11 are preserved. The generated empty target includes
V1–V12. No live migration is performed. See [G6 contract](../design/g6-payments.md).

G4 item 3, 2026-11-28: **V10** serializes Scheduling mutations with Booking/Payment
writes and adds immutable screening revisions plus Booking references. Existing
records get explicit G4_BASELINE evidence; original application rows are unchanged.
**V11** retains required historical Movie/Hall references through generated foreign
key columns. Empty targets now include V1-V11 with 45 RLS-enabled tables. Inspect,
back up and rehearse before applying V10 then V11 to an installed V9 database;
earlier installations also require their missing subsequent migrations in order.
Never replay installed migrations or use current_db.sql as an upgrade. Local
populated V9-to-V10 rehearsals fingerprint all 43 original tables; final empty
target regression passes 62 checks. No live deployment is performed. G4 item 4
adds read-only public queries without another migration; hold acquisition/expiry
and provider integration remain G5/G6. See [G4 report](../reports/g4-implementation.md).

G4 item 1, 2026-11-28: **V9** adds server-controlled optimistic Showtime versions
and permits rebuilding only unused inventory with no Booking history for a Hall
move. Physical seats/lifetime Hall locks and historical allocations remain protected.
Empty targets include V1-V9 (43 tables); inspected V8 databases apply V9 only after
backup/rehearsal. No live deployment is performed. See [G4 contract](../design/g4-scheduling.md).

G3 update 2026-11-28: **V8** tightens existing Catalog/Scheduling guards without
changing application rows or adding tables. Archived Movies reject every newly
inserted Showtime, including REMOVED. Archive/duration checks use current server
time rather than transaction-start time, preserving past screening timing when
a transaction crosses Showtime start. V1-V7 remain unchanged. The generated empty
target includes V1-V8 and 43 RLS-enabled tables. An inspected V7 installation gets
V8 only; installed V3-V5 bundles still need V6, V7, then V8 after backup/rehearsal.
V8 is **not deployed live** by G3. See [G3 contract](../design/g3-catalog-venue.md).
Earlier status paragraphs retain their original delivery context.

G2 update 2026-11-25: **V7** adds Identity-owned `email_change_operations` with
actor/key uniqueness and RLS. The generated empty target includes V1-V7, 43 tables.
Installed V3-V5 bundles require V6 then V7 after inspection/backup/rehearsal; installed
V6 requires V7 only. Neither V6 nor V7 is deployed live by G2. No applied migration
is changed. [Email-change design](../design/email-change.md) documents the runtime contract.
Earlier V6/42-table counts below describe that delivery's baseline.

# Database alignment with SRS and D01–D10

G1 application update 2026-11-19: [settings contract](../design/booking-settings.md)
uses the installed V3 version/audit/snapshot functions. New **V6** adds finite-time
constraints without rewriting any data. The generated empty-database target now
includes V1–V6. An installed V3–V5 bundle receives **V6 only**, following the
[G0 migration protocol](g0-migration-readiness.md); V6 has not been deployed live.
PGlite regression: 56 checks passed, including populated legacy upgrade, unchanged
deadline/refund provenance, replay refusal and timestamp overflow rollback.

G0 readiness 2026-11-18: [read-only installed-baseline inspection and migration/recovery protocol](g0-migration-readiness.md)
records the unchanged bundled V3–V5 installation, six isolated backup/backfill/rollback
checks and a fresh 53-check alignment pass. No live migration was performed; native
restore/concurrency and G11 operational evidence remain required before rollout.

**Live deployment 2026-11-17:** project `leucrucxpewlycahddvt` now has 42 application tables after atomic migration `20261117152331`. All original-column fingerprints matched the private 22-table recovery point. See [deployment evidence and remaining integration](supabase-deployment-2026-11-17.md). Do not rerun V3–V5/current_db.sql on this already-upgraded project; the installation paths below apply to other baseline states.

Updated 2026-11-17. The supplied [original export](current_db.before-alignment.sql) is preserved byte-for-byte. It contains split/duplicate composite-FK declarations and omits functions/indexes/triggers; it is not an executable migration or proof of the live schema.

[current_db.sql](current_db.sql) is now a **generated executable target for an empty database**, assembled from V1–V6, with 42 application tables. It is not a fresh Supabase export. Applied V1–V5 remain unchanged.

## Installation

For a dedicated PostgreSQL developer database with sample data, use the
[local development setup](../setup/local-development.md).

| Database state | Path |
|---|---|
| New empty application database | current_db.sql once, OR V1 → V2 → V3 → V4 → V5 → V6. Choose one. |
| Installed complete V1+V2 | Inspect actual schema/history, back up and rehearse on a copy; then V3 → V4 → V5 → V6. Never run current_db.sql over it. |
| Installed V3–V5 bundle | Inspect/backup/rehearse through the G0 protocol; apply V6 only. Preserve captured snapshots and history. |
| Unknown/drifted schema | Inspect actual composite keys, types, constraints, functions, indexes, triggers and data first. V3 fails its baseline preflight rather than inventing missing live objects. |

Each migration is transactional and runs once. A real rollback needs a recoverable backup and deployment-specific plan; no destructive down-migration is provided. The application still does not run Flyway automatically.

## Changes

| Area | Database implementation |
|---|---|
| D01/D09 | Immutable settings versions/current pointer, optimistic Admin update, captures on Booking/Showtime, preserved legacy 10/10/15 and one-time refund transition 180. |
| D03 | One Staff Cinema assignment with audit; separate COUNTER buyer/channel and cash receipt, without fake Customer/provider. |
| D04 | Customer-only profile/reset guards, current verified email, immutable reset identity/expiry/consumption, revoked old Admin tokens. |
| D02/D05 | Requests/seats/budget reservation, one live claim per seat, audited review/system processing, multiple partial reversals, verified completion and safe unsuccessful closure. |
| D06/D09 | E=N−A−R−B, pending-zero versus USED/full refund, one original QR, immutable purchase snapshot, original check-in signature, Showtime-based history view. |
| D07/D08 | Verified original-VND source facts, provider occurrence times, external inputs/revisions, period allocations, immutable per-Cinema monthly snapshots, actual accepted admissions and exclusion of test data. |
| D10 | Conservative activity/access baseline and audit, eligibility, encrypted-package/index/retrieval metadata and recovery-run evidence. |

Source module ownership remains unchanged: Booking orchestrates settings/refunds/reporting composition; Payment verifies money/provider operations; Tickets owns rights, Validation actual check-in audit, Identity actors and Venue Cinema context. Application modules exchange public contracts. SQL functions use trusted backend principal IDs and security invoker; no browser Supabase grants are added. Database evidence cannot authenticate a provider by itself.

Settings use a numeric domain rejecting fractions and values outside int32 representation (1–2,147,483,647), a technical limit rather than the rejected business ceilings. PostgreSQL time overflow fails atomically. Money retains existing precision and original provider quotes.

The owner confirmed the remaining D08 daily rule: adjustments for a closed source period use **the first day of the next open month**, retaining the provider date/original period and server recording time separately. V5 validates source amount/component/basis and adjustment effective date.

## G7 check-in receipt

V14 extends the existing validation audit with the remaining allowance captured
by each accepted operation. Existing audit rows stay intact. Apply V14 after
V13 before enabling the Staff API. See the [G7 contract](../design/g7-ticket-validation.md).
My Tickets uses the V4 rights view and Showtime-based history rule.

## G8 counter scope and receipts

V15 adds an immutable original Cinema to a Counter Booking, backfilled from its
captured Hall. It keeps cash confirmation and the whole-group admission audit
consistent at the database boundary. Apply it after V14. See the
[counter runtime contract](../design/g8-counter-sales.md).

## G9 refund evidence

V16 adds a durable dispatch timestamp and decision idempotency key. New
Customer Payment Reversals use the original capture's minor units allocated
over historical seats. Apply it after V15. See the
[refund runtime contract](../design/g9-customer-refunds.md).
V20 stops new Customer refund dispatches and validates manual transfer
evidence. It preserves existing reversal evidence and attributes manual
completion to the confirming Admin. Apply it after V19.

## G10 reporting

V17 keeps existing facts, allocations and snapshots immutable. It uses captured
screenings for new allocations and serializes closing with source and unresolved
operation writes. Rehearse and apply V17 only after V14?V16 are installed.
See [G10 reporting](../design/g10-reporting.md).

## Integration still pending

- Booking/Payment services still need atomic workflows, actual QR encryption, provider authentication, idempotent dispatch/reconciliation and coherent confirmation/financial-fact writes. Unknown historic provider dates are not fabricated; old successful reversals lacking verified evidence may be enriched once after reconciliation.
- Reporting API/Excel and fixed per-Cinema closing are delivered by G10. Production reporting needs the source-backed first opening date and the installed V17 feature set.
- D10 tables do not upload/encrypt storage objects, schedule backup, restore keys, alert operators or purge history. Existing FK/history protections remain; G11 must implement verified dependency-safe removal and measured restore before cleanup. App Admin gains no infrastructure permissions.
- Rehearse native PostgreSQL multi-connection races and workload-specific grants/policies. Live migration/read-only checks are recorded above; no provider operation, archive deletion or RPO/RTO success is claimed.

## Verification

```powershell
npm.cmd install --prefix artifacts/schema-validation --no-audit --no-fund --ignore-scripts @electric-sql/pglite
node tests/test-data/build-database-schema.mjs --check
node tests/test-data/check-database-alignment.mjs
```

The isolated [PGlite PostgreSQL engine](https://pglite.dev/docs/about) uses [btree_gist](https://pglite.dev/extensions/). The 2026-11-19 run passed **56 checks**, including empty creation and populated V1+V2 upgrade, original snapshots/reset revocation, composite keys, 12-seat admission after lowering the global maximum, counter cash, partial/full refunds, safe closure/replay after resale, source dates, missing report inputs, immutable snapshots, retention/RLS and finite-time overflow. PGlite does not prove native concurrency or live integration; G1 separately ran native two-session and real backend/browser settings tests. Evidence: `artifacts/schema-validation/results.json` and [G1 report](../reports/g1-implementation.md).

After changing migration sources, regenerate with `node tests/test-data/build-database-schema.mjs`, then verify. Do not independently hand-edit the generated schema. Regeneration never overwrites the original export.
