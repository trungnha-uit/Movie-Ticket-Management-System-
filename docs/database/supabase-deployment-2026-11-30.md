# Supabase schema upgrade — 2026-11-30

Applied to project `leucrucxpewlycahddvt` (Movie-Ticket-Management-System, PostgreSQL
17.6) at the owner's explicit request to update the Supabase schema. No application
row was deleted/recreated and no charge, refund, Ticket or admission was generated.

## Inspected baseline and migration

The project was ACTIVE_HEALTHY. History contained only the previously installed
`20261117152331 / srs_alignment_v3_v5_with_private_recovery_point`. Read-only
inspection confirmed 42 application tables, all RLS-enabled, no V6 finite-time
constraints and no V7/V9–V13 objects. There were no held Bookings or unresolved
Payment Attempts/reversals. V1/V2 were manual and V3–V5 bundled; none were replayed.

Supabase applied one new migration:

**`20261130093955 — g6_v6_v13_with_private_recovery_point`**

| Sources | Delivered schema |
|---|---|
| V6 | Finite settings/Booking/Showtime timestamps |
| V7 | Durable email-change operations with RLS |
| V8 | Archived-Movie and current-time catalog/scheduling guards |
| V9 | Server-controlled Showtime version and guarded unused inventory rebuild |
| V10 | Shared purchase/mutation serialization and immutable screening revisions |
| V11 | Historical revision Movie/Hall foreign keys |
| V12 | Durable dispatch/checkout and write-once provider references |
| V13 | Original-VND full-system-reversal accounting |

The exact reviewed SQL has SHA-256
`2b932a453fbfef725d9d25c25c07ca805f2d99883af7342cb06be8e836be0e07`.
Source SHA-256 values are recorded in the ignored deployment manifest and private
deployment metadata. The builder strips only source transaction boundaries and
wraps the unchanged V6–V13 bodies with a baseline check, five-second lock timeout,
120-second statement timeout, private recovery point and original-column checks.
All affected application tables are locked together; a changed baseline or active
purchase fails rather than replaying scripts or racing an in-flight transaction.

V1–V13 source files are preserved. `current_db.sql` remains the generated empty-DB
target, not an upgrade script or a live data export. An installation with this
bundle already has V6–V13 even though history has one bundle row. Future changes
must inspect this state and apply subsequent migrations; do not replay V1–V13.

## Backup and native rehearsal

A full native custom-format database archive was obtained with `pg_dump` over SSL,
with ownership/ACL commands omitted. The archive was encrypted with AES-256-GCM,
reread, authenticated and checked by SHA-256 before use. Encrypted archive size:
**631,313 bytes**. No database credentials, account/password rows or key bytes
were printed or committed.

The decryption key is retained outside the repository and temporary directory in
a current-user-only recovery directory. Its path is recorded in ignored
`backup-manifest.json`; keep it independently of the archive. Live original table
ACL/RLS and object definitions are also retained in the private recovery point.

Two fixed disposable PostgreSQL databases were used:

- `g6_live_restore`: restored the actual application schema/data from saved backup,
  applied V6–V13, matched all 42 original-column fingerprints and checked 45 RLS tables.
- `g6_atomic_restore`: restored the same backup again, ran the exact deployment
  SQL with an injected failure before COMMIT, verified rollback to 42 tables with
  no new guard/recovery schema, then successfully applied the unchanged atomic SQL.

This verifies the application recovery/upgrade scope. Managed Supabase schemas
were included in the archive but not restored into vanilla local PostgreSQL.
It is not a full-platform disaster-recovery drill, off-site backup policy or proof
of G11 RPO/RTO. No old private snapshot was blindly restored over later data.

## Atomic private recovery point

Schema: **`movie_app_pre_g6_20261130_093641`**.

It contains typed snapshots of all 42 pre-upgrade application tables, original
column/fingerprint/count manifests, function/constraint/index/trigger/view/access
definitions and source/backup hashes. All 45 recovery tables have RLS enabled.
PUBLIC and `anon`, `authenticated`, `service_role`, `authenticator` have no schema
access. The older `movie_app_pre_srs_20261117_152030` recovery point was preserved.
This same-database copy supplements the encrypted native backup; it is not an
independent disaster-recovery backup and must not be automatically deleted/restored.

## Actual post-deployment verification

Verified at **2026-11-30 09:40:29 UTC / 16:40:29 Vietnam time**:

| Check | Result |
|---|---|
| Migration API and history | PASS: new bundle recorded, older history preserved |
| Application tables / RLS | PASS: 45 / 45 |
| Original tables | PASS: all 42 original-column fingerprints unchanged |
| Existing counts | Users 2, Movies 1, Showtimes 0, Bookings 0, Tickets 0; unchanged |
| V6 guards | PASS: all 3 finite-time constraints present |
| V7/V10 | PASS: email-change and both screening-reference tables present |
| V11 | PASS: both generated historical reference columns present |
| V12 | PASS: dispatch/checkout columns and immutable-reference guard present |
| V13 | PASS: original-VND complete-reversal branch installed |
| Settings | Unchanged: 10 seats / 10 hold minutes / 15 buffer minutes / 180 refund minutes |
| Ticket rights/history readers | PASS: execute and return zero rows for current data |
| Views | PASS: all application views use security_invoker=true |
| Recovery access | PASS: client-role usage false; recovery RLS enabled |
| Security advisor | INFO only, no WARN/ERROR |

The advisor reports 115 RLS-without-policy tables across the application and
private recovery schemas. This matches the backend-only access model; no browser
policies or schema grants were added to silence the notice.
[Advisor explanation](https://supabase.com/docs/guides/database/database-linter?lint=0008_rls_enabled_no_policy).

## Evidence and follow-up

Ignored evidence is in `artifacts/supabase-g6-upgrade/`: encrypted native archive,
backup/rehearsal/atomic/deployment manifests, reviewed `upgrade.sql`, API result,
migration history, live verification and before/after advisor reports. Reproducible
preparation/build/rehearsal scripts are in `tests/test-data/`; they never infer
that this installed bundle is eligible to run again.

This updates database schema only. Backend/frontend deployment, provider webhook
end-to-end acceptance and deferred PayPal work retain their separate status.
G7–G11 application/operational acceptance is not completed by this migration.
