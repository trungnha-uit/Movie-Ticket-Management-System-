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
   Verification: all 6 `BookingSettingsPersistenceTests` passed against isolated
   native PostgreSQL 17 on loopback port 15433, including both publication/creation
   lock orders and the retained/new 15/7-minute boundary cases.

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

5. Admin form: `/admin/settings` is the fifth workspace item, retaining sidebar,
   document and server role checks. Four fields, effective time/version/actor,
   CSRF-protected optimistic save, invalid-input and availability errors, explicit
   reload on conflict. Shared request correlation implements the G0 HTTP metadata.
   Added safe login/Google return support for the canonical route; no `/setting`
   alias or external redirect permission was added. OpenAPI and glossary updated.

Final verification (2026-11-19, Java 21.0.12.1, PostgreSQL 17.12, Chrome 157 on Windows):

| Verification | Actual result |
|---|---|
| Backend focused G1/Admin/Tickets/poster regression plus Google return guards | 94 PASS, 0 failure/error/skip; includes 6 native persistence, 1 real HTTP/JDBC, 18 settings security and 7 return-path cases |
| `node tests/test-data/check-database-alignment.mjs` | 56 PASS, isolated PGlite; fresh schema and populated upgrade |
| TestCafe selection/settings/recovery | 16 PASS, mocked HTTP |
| TestCafe Admin workspace/Movie regression | 24 cases passed across initial run and targeted retest; old four-item sidebar assertion updated to five and retested |
| `node tests/test-data/run-g1-settings-e2e.mjs` | 1 PASS, real password sign-in → Settings PUT with CSRF → reload → public policy read; separate `g1_browser_tests` database |
| `node --test tests/test-data/check-admin-prefetch.mjs` | 9 PASS |
| Frontend lint/production build | PASS |
| Generated schema/OpenAPI reproducibility and `git diff --check` | PASS |

Commands for backend regression (inside `backend`, with the dedicated
`G1_TEST_DB_URL` in [test setup](../setup/running-tests.md)):

```powershell
.\mvnw.cmd '-Dtest=BookingSettings*Tests,Admin*Tests,MyTicketsTests,TicketQrTokensTests,MoviePostersTests' test
.\mvnw.cmd '-Dtest=BookingSettingsSecurityTests,GoogleReturnNavigationTests' test
```

The initial real-browser run exposed the missing Settings login return URL and was
fixed/retested. A later test-only failure used unsupported async ClientFunction
syntax; replacing it with a Promise produced the final pass. No failed run is
presented as a pass. Screenshots/logs remain under ignored
`artifacts/page-recovery-e2e/`, `artifacts/g1-settings-e2e/`,
`artifacts/g1-backend/` and `artifacts/schema-validation/`.

Commit mapping: requirement 1 `21b07bc`; requirement 2 `51e0831`; requirement 3
`252b639`; requirement 4 `7cc0066`; requirement 5 is the commit containing this
final report and Admin form. V1–V5 and the original database export are unchanged.

Limitations: V6 is prepared/rehearsed locally, **not deployed to Supabase**. Follow
the installed-baseline recovery protocol before rollout. G4–G9 creation/payment/
refund/history/Staff workflows retain their own integration/acceptance gates;
browser selection is still explicitly a demo preview, not an acquired hold.
No provider, performance-load, backup/restore or full CFG/SRH-family pass is claimed.
The [traceability overlay](../../tests/traceability/g1-settings.md) records exactly
which layers passed and which dependent workflows remain Not Run.
