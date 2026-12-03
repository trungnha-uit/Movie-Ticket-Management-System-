# Supabase schema upgrade — 2026-12-03

Project `leucrucxpewlycahddvt` (Movie-Ticket-Management-System, PostgreSQL 17.6)
installed V14–V17 as atomic migration
`20261203092607 / g10_v14_v17_admissions_counter_refunds_reporting`.
The installed V1–V13 baseline and both prior history records were preserved.

| Source | Scope |
| --- | --- |
| V14 | Captured allowance for replay of accepted check-ins |
| V15 | Original Counter Booking Cinema and counter cash/admission consistency |
| V16 | Refund decision replay, dispatch evidence and original provider quote allocation |
| V17 | Captured reporting basis, monthly close and actual money/admission views |

The exact applied SQL has SHA-256
`f4950525367a233a34e473564a466fe7416ac31603efd9d34917c98393d031ad`.
It runs V14–V17 in order in one transaction with lock and statement timeouts.
It fingerprints every original column across the 45 application tables before
and after the migration. The migration aborts if the inspected baseline
differs, a purchase or reversal is unresolved, or the original data changes.

## Backup and verification

A full native `pg_dump` archive was encrypted with AES-256-GCM, read back and
authenticated before use. Its encrypted size is 752,621 bytes. The application
schema was restored into disposable PostgreSQL database
`g10_live_rehearsal_20261203092529`. An injected failure at the commit boundary
rolled back V14–V17. The exact migration then passed on the same restored
baseline and all 45 original-table fingerprints matched. The archive and
verification evidence are in ignored `artifacts/supabase-g10-upgrade/`. The
decryption key is outside the repository in the existing private recovery
directory. This rehearsal covers application-schema recovery.

Read-only live verification at 2026-12-03 09:26:41 UTC confirmed the upgrade:

- All 45 application tables have RLS and all application views use
  `security_invoker=true`. The `anon` and `authenticated` roles have no
  schema usage. Supabase security advisors returned INFO only.
- Existing counts were preserved: 3 Users, 1 Movie, 1 Showtime, 2 Bookings and
  1 Ticket.
- The new reporting readers execute successfully. They returned 2 captured
  Booking references, no actual financial or attendance rows, and the Ticket
  rights reader returned 1 row.

This operation changed the database schema. Redeploying the application and
configuring the documented first Cinema opening date are separate from the
database upgrade. See [G10 reporting](../design/g10-reporting.md).
