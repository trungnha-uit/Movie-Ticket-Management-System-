# G1 implementation

Scope: the five checklist requirements in the SRS alignment plan, one commit each.
Sources: business rules 2/7–10/16–20; ADR 0008/0016/0018; G0 contracts;
CFG-01–16 and SRH-01–18; database guide/deployment record; test plan/setup.

1. Versioned settings: Booking public contract, strict Admin API, immutable SQL
   version/audit persistence from V3, optimistic update and checked Java arithmetic.
   Verification: `BookingSettingsTests` and `BookingSettingsSecurityTests` passed
   on Java 21, including role/CSRF, malformed numeric values and stale publication.

2. Captured settings: V3's authoritative creation/immutability triggers retained;
   added native PostgreSQL integration tests for old/new Booking snapshots,
   predecessor buffer boundaries, Showtime edits, rollback and publication/creation
   blocking observed through `pg_blocking_pids`. `capture()` retains its lock in
   the outer transaction; creation never reads a mixture of settings values.
   Verification: all 4 `BookingSettingsPersistenceTests` passed against isolated
   native PostgreSQL 17 on loopback port 15433, including the two-session race.

No live schema deployment is implied. V1–V5 and the installed bundled migration
must not be replayed. End-to-end purchase/payment and Staff admission APIs remain
the responsibility of G4–G8; G1 verifies their settings persistence seams.

3. Migration: V6 enforces finite API-representable timestamps. Existing native
   overflow already aborts creation atomically. V3/V4's checks/triggers/backfill are
   reused, never edited or replayed. Generated empty-DB target includes V6.
   PGlite: 56 PASS, including populated V1/V2 upgrade, original deadline and legacy
   180 transition provenance, rejected replay after changing global configuration,
   12-seat purchase/admission, finite publication and schedule overflow rollback.
   Native tests also verify V6 preserves a genuine captured 60-minute refund policy.

4. Limits and admissions: removed the fixed frontend 10-seat limit and recovery
   message. Public no-audit selection policy read, failure/retry state, refresh on
   focus and deselection above a lowered limit. Reviewed installed V3/V4 constraints
   and count-based check-in. PGlite regression now lowers global maximum to 4 after
   issuing a 12-seat Ticket, accepts all 12 original admissions, and rolls back a
   new 5-seat hold completely. TestCafe: 3 selection cases and 6 page-recovery cases
   passed (Chrome headless, mocked HTTP; no real hold/payment claim). Frontend lint
   and production build passed; updated API security tests passed.
