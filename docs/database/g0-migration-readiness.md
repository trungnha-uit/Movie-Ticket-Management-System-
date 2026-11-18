# G0 database migration readiness

Recorded 2026-11-18. Scope: inspect the installed baseline and rehearse backup,
backfill, failure rollback and isolated recovery. This does not deploy a migration
or establish G11 disaster recovery readiness.

## Installed baseline inspected read-only

Project `leucrucxpewlycahddvt`, PostgreSQL 17.6. Supabase migration history still
contains `20261117152331 / srs_alignment_v3_v5_with_private_recovery_point`.
V1/V2 were manual and V3–V5 were bundled; absent individual rows never authorize
replaying those scripts. The [2026-11-17 deployment record](supabase-deployment-2026-11-17.md)
remains the deployment source. Current read-only inspection found:

| Metadata | Observed |
|---|---|
| Application tables / RLS-enabled tables | 42 / 42 |
| Constraints / indexes / functions in `movie_app` | 310 / 106 / 43 |
| Settings current values | 10 seats / 10 hold minutes / 15 buffer minutes / 180 refund minutes |
| Booking captured settings columns | `captured_max_seats`, `captured_hold_minutes`, `captured_refund_minutes`, numeric storage |
| Settings version ID | bigint; values numeric with validated positive int32 domain |
| Four views | `actual_movie_admissions`, `customer_ticket_history`, `eligible_transaction_archives`, `ticket_admission_rights`; all `security_invoker=true` |
| Original check-in signature | `check_in_ticket(uuid,text,uuid,uuid,integer)`, invoker |
| Other inspected invoker signatures | `change_system_settings(uuid,bigint,numeric,numeric,numeric,numeric)`, `request_customer_refund(uuid,uuid,uuid,uuid[],text)`, `close_report_month(uuid,uuid,text,date)` |
| Private recovery schema | `movie_app_pre_srs_20261117_152030` still exists; not read/restored/exported in G0 |

Metadata results are retained in ignored
`artifacts/g0-database-recovery/live-metadata-tool-result.json`. No account rows,
password hashes, purchase rows or secrets were retrieved. Counts/signatures are
baseline observations, not a complete live drift comparison or ongoing health test.
Reinspect actual objects/data immediately before any later deployment.

## Subsequent migration protocol

1. Preserve applied V1–V5 byte-for-byte. No schema delta is needed merely to record
   G0 interfaces/OpenAPI, so **no empty V6 or replay migration is created** here.
   The first necessary application schema delta uses V6 (or the next unallocated
   version after a fresh inspection), with a new Supabase deployment-history entry.
2. G1–G11 first compare their required contracts to installed functions/constraints.
   Reuse the installed settings/refund/rights/reporting functions through owning
   adapters. Concrete future deltas may include durable operation dispatch/result
   replay, optimistic row revision metadata, or archive transfer/index integrity;
   these require their own acceptance-driven implementation, not speculative tables.
   Existing version/amount/rights evidence remains authoritative.
3. Before applying a real delta, record source/build/application versions and
   checksums, installed objects/history, original-column fingerprints, row counts,
   pending payment/refund/rights conditions and required key/config/assets inventory.
   A schema-only dump or same-DB recovery schema is not a verified external backup.
4. Obtain a full operator-controlled recoverable backup in the native deployment
   format, with protected credentials/keys outside the repository. Verify archive
   hash, isolated restoration and source relationships before mutation. Use reviewed
   lock/statement timeouts, write coordination and transaction boundaries. Application
   role does not grant backup/restore privileges. Do not enable automatic Flyway
   baselining/replay against this manually/bundled installed history.
5. Backfill only genuinely absent snapshots. Preserve historic 10/10/15 and original
   hold deadlines; missing refund policy gets one-time transition 180 with provenance.
   Do not overwrite genuine snapshots or reapply newer global values. These backfills
   already exist in V3; a future migration must not repeat them as if absent.
   Rehearse populated upgrade, boundary/role/replay/constraint checks and rollback
   against a copy of the actual installed state before deploying a concrete delta.
6. Prefer atomic transaction rollback before commit and compatible application rollback
   while retaining an additive schema. A committed destructive reversal requires an
   operator-reviewed replacement restore, a coordinated write stop and reconciliation
   of post-cutoff payments/admissions/refunds. Never blindly restore the old private
   snapshot over later transactions, resend charge/refund, resurrect rights, disable
   FK/RLS/history guards or replay V1–V5 to recover.

Regenerate `current_db.sql` only when source migrations change, using the existing
builder, then check it. It remains an empty-database target, never an upgrade script.

## Rehearsal and reproducible verification

The [recovery runner](../../tests/test-data/check-g0-database-recovery.mjs) accepts
no database URL and reads no `.env`. It uses the same isolated PGlite engine as the
existing alignment suite, creates synthetic V1/V2 data with HELD and paid CONFIRMED
Bookings, a verified FAKE/TEST Attempt, one Ticket and venue/seat relationships.
Its synthetic login hashes are unusable fixture values, not real credentials.

It writes complete engine dumps to ignored artifacts, rereads and checks the bytes,
then restores those persisted bytes into separate engines. SHA-256/size, source
migration hashes and result/fingerprint manifests are written to `results.json`.

```powershell
node tests/test-data/check-g0-database-recovery.mjs
node tests/test-data/check-database-alignment.mjs
node tests/test-data/build-database-schema.mjs --check
```

Results on 2026-11-18:

| Check | Result |
|---|---|
| Separate restore of populated pre-upgrade backup: rows, constraints, functions, trigger definitions/modes | PASS |
| Isolated V3–V5 upgrade: 42 tables and every original-column fingerprint preserved | PASS |
| Legacy captured settings/provenance/deadline and paid Ticket identity | PASS |
| Injected next-migration failure after DDL/settings write: full rollback, no probe table or changed settings | PASS |
| Separate restore of current baseline: data/guards, 42 RLS tables, settings validation and usable Ticket rights | PASS |
| Replacement rollback from old backup then upgrade again, preserving original-column fingerprints | PASS |
| Existing isolated alignment suite | 53 PASS |
| Generated empty-DB schema consistency | PASS; V1–V5 unchanged |

Artifacts: `artifacts/g0-database-recovery/results.json`, `before-upgrade.tar.gz`,
`before-next-migration.tar.gz`, and existing `artifacts/schema-validation/results.json`.
Each run creates fresh synthetic IDs/timestamps, so backup/fingerprint hashes vary;
comparisons are between the matching before/after states within that run.

Limits: PGlite backup files are engine-specific test artifacts, **not native
PostgreSQL/Supabase production backups**. Docker daemon was unavailable; no native
multi-connection race, pg_dump/pg_restore, external storage/key recovery, provider,
archive transfer, application E2E or measured RPO/RTO was executed. A real future
migration must rehearse its own delta and native restore before live deployment.
G0 prepares/test-checks the process; G11 infrastructure and operational acceptance
remain open.
