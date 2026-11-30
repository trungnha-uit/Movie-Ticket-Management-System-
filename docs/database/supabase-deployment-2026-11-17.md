# Supabase deployment — 2026-11-17

Subsequent deployment: [2026-11-30 V6–V13 upgrade](supabase-deployment-2026-11-30.md).
The report below remains the historical V3–V5 record; the later report is the
current installed-state reference. Neither bundle is safe to replay.

Applied to project `leucrucxpewlycahddvt` (Movie-Ticket-Management-System, PostgreSQL 17.6) following the owner's explicit instruction to change the live database. No database recreation, application-row deletion or provider operation was performed.

## Applied migration

Supabase records **20261117152331 — srs_alignment_v3_v5_with_private_recovery_point**. This is one atomic deployment of the reviewed V3/V4/V5 sources, not three separate remote history entries. V1/V2 were already installed manually and had no Supabase migration-history records. Do not rerun V1–V5 or the generated new-database script on this project.

| Source | SHA-256 of normalized SQL deployed |
|---|---|
| V3__versioned_settings_and_counter_sales.sql | e9bbd046e7802c2cd228122bf8d8dbc6f4043eb01f92172907919af2bcd39b56 |
| V4__refunds_and_admission_rights.sql | aa3c2fc523c4b6ca3fce63e1906cce68d37f1d2c0a734b4aff3dd9f6fffeae21 |
| V5__reporting_and_retention_evidence.sql | b5ce6080cae04778c8ece6c16ea5364d16b3bd78d85a6865990f3e0315bf640f |

The [deployment builder](../../tests/test-data/build-live-database-upgrade.mjs) strips the source transaction boundaries and wraps the reviewed sources in one transaction. It acquires source-table locks with a 5-second acquisition timeout and a 120-second statement timeout, copies pre-upgrade data/definitions, applies the schema and checks all original-column fingerprints before commit. Supabase returned success; subsequent read-only verification completed at `2026-11-17 15:24:05 UTC` (22:24:05 Vietnam time).

## Data preservation and recovery point

Private schema: **movie_app_pre_srs_20261117_152030**.

- Holds typed snapshots of all 22 original application tables, original column metadata, constraint/index/function/trigger/access definitions, source hashes and row-count/fingerprint manifest.
- Post-deployment verification matched every original table's row count and every original column's fingerprint. Accounts remain 2, Movies 1; Bookings, Tickets, Payment Attempts and reversals remain 0.
- Client roles `anon`, `authenticated`, `service_role` and `authenticator` have no schema access. Snapshot tables also have RLS enabled. No user rows/password hashes were exported into the repository or tool output.
- This is a same-database pre-upgrade recovery point, **not an off-site backup or proof of D10 RPO/RTO**. Do not expose it via Data API, delete it automatically or blindly restore old schema over subsequent transactions. A real restore requires an operator-reviewed plan using its manifest and current migration/application state.

The installed schema has `touch_updated_at` hooks. V3 preserves historic Booking/Showtime timestamps by temporarily pausing only those timestamp hooks around the backfill and restoring their original enabled modes. All FK and business-consistency guards remain enabled. Captured settings references use the inserted settings version rather than hard-coded generated IDs.

## Verification

| Check | Result |
|---|---|
| Isolated SQL suite | 53 PASS, including populated V1+V2 upgrade, settings, counter cash, refund/rights and reports. |
| Atomic deployment rehearsal | PASS using live function definitions/timestamp hooks and synthetic populated fixtures; all 22 original-column fingerprints unchanged, hooks restored. |
| Live application tables / RLS | 42 tables; 42 with RLS enabled. |
| Initial settings | max_seats=10, m_seat_holds=10, m_movie_gap=15, m_refund=180. |
| Views | All four new views use security_invoker=true. |
| Check-in entry point | One original-signature function; no obsolete overload. |
| Live guard smoke | Fractional/zero settings rejected; missing Admin actor rejected; current configuration remains version 1 with one version row. |
| History/admission readers | Execute successfully; return zero rows for the current empty Ticket dataset. |
| Original data / recovery point permissions | Fingerprints match; client-role recovery-schema access is false. |

Evidence is retained under ignored `artifacts/schema-validation/`: `results.json`, `live-rehearsal-result.json`, `live-upgrade-manifest.json`, `live-upgrade.sql` and `live-deployment-result.json`. These artifacts contain schema/results, not exported user rows. The recovery point itself stays on Supabase.

## Advisors and remaining application work

No WARN/ERROR security finding was returned. Advisors reported INFO only:

- [RLS enabled without policies](https://supabase.com/docs/guides/database/database-linter?lint=0008_rls_enabled_no_policy): 67 tables across private application/recovery schemas. This matches the backend-only architecture; do not add public browser policies to silence it.
- [Unindexed foreign keys](https://supabase.com/docs/guides/database/database-linter?lint=0001_unindexed_foreign_keys): 44; evaluate against actual workload during performance work.
- [No primary key](https://supabase.com/docs/guides/database/database-linter?lint=0004_no_primary_key): 24 recovery snapshot/metadata tables, deliberately copied as recovery data rather than application CRUD tables.
- [Unused indexes](https://supabase.com/docs/guides/database/database-linter?lint=0005_unused_index): 15 in the minimally populated project; do not remove consistency indexes based on absence of workload.

Backend/API/UI still require the integration described in the [database guide](README.md), particularly Customer-only profile/reset behavior, refund-aware MyTickets rights/history, transactional provider/financial-fact writes and report composition. Storage/backup/archive workers, native multi-connection race tests and measured RPO/RTO remain pending. Deployment does not claim those features are complete.
