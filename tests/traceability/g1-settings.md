# G1 settings verification — 2026-11-19

SRS ID-22 / BM21 / QD58–59 / UC-23; related ID-04/10/12/13/19.
Modules: Booking (settings owner), Scheduling (captured buffer), Tickets/Validation
(purchased rights), Identity/shared (authorization/CSRF/correlation), React Admin
and seat-selection guidance. [Runtime design](../../docs/design/booking-settings.md),
[report](../../docs/reports/g1-implementation.md).

| Cases | Executed evidence | Result and scope |
|---|---|---|
| CFG-01, SRH-17 defaults | PGlite `check-database-alignment.mjs`, MockMvc read | PASS 10/10/15/180 initialization; refund-request cutoff belongs to G9 |
| CFG-02/03/04, SRH-01/02/03 | `BookingSettingsSecurityTests`, `BookingSettingsTests`, `BookingSettingsHttpIntegrationTests`, Admin TestCafe | PASS roles/CSRF, strict numbers, mixed-update rejection, above discarded ceilings, int32 maximum, overflow, real persisted audit |
| CFG-05/07/09, SRH-04/05 | `BookingSettingsPersistenceTests`, PGlite | PASS immutable Booking snapshots and exact captured duration, old/new versions; 12-seat purchase and admission after lowering global max; over-limit hold rollback |
| CFG-06 | Native snapshot immutability and PGlite original-deadline checks | Persistence PASS; actual payment retry/browser refresh against G6 remains Not Run |
| CFG-08/10 | `booking-settings.test.js` | PASS mock UI refresh, count/limit, deselection, no hard-coded fallback; actual submit race against G5 hold API remains Not Run |
| CFG-11/12/13 | Native PostgreSQL scheduling test | PASS preceding 15-minute and new 7-minute boundaries, retained buffer on edit; full Admin Showtime UI/API remains G4 |
| CFG-14, SRH-04 | Native two-session tests, `pg_blocking_pids` synchronization | PASS publication-before-creation and capture-before-publication ordering, coherent versions and new Cinema settings |
| CFG-15, SRH-18 | PGlite populated V1/V2 upgrade/replay refusal; native V6 test | PASS historical 10/10/15, one-time 180 transition provenance, preserved original deadline and genuine 60-minute snapshot; live V6 deployment Not Run |
| CFG-16 | PGlite configured 12-seat Ticket after global reduction to 4 | PASS SQL actual-admission allowance independent of global max; Staff browser workflow remains G7/G8 |
| SRH-15/16 | `admin-settings.test.js`, MockMvc role tests, Admin regression suites | PASS `/admin/settings` direct load/refresh/navigation/layout, no `/setting`, Customer/Staff denial; new Showtime/Staff routes outside G1 remain Not Run |
| SRH-06–14 | No new refund/history acceptance execution in G1 | Not Run at workflow level; G7/G9 dependencies unchanged |

Native tests use only `jdbc:postgresql://127.0.0.1:15433/g1_tests`, created in the
disposable `movie-ticket-g1-tests` container (PostgreSQL 17). Setup refuses any
other database URL. SQL regression uses isolated PGlite, no `.env` connection.
MockMvc HTTP integration uses real Spring Security/services/JDBC with a test session
principal, not a mocked settings service. Browser tests use mocked HTTP and are
labelled accordingly. No provider, live migration, performance or recovery claim.

`admin-settings-live.test.js`, driven by `run-g1-settings-e2e.mjs`, additionally
tests the real browser sign-in, CSRF-protected publication, reload and public policy
read against Spring Boot and the separate disposable `g1_browser_tests` database.
Its first run caught the missing canonical login return route; frontend and Google
allowlists were corrected without accepting external/root-alias destinations.
`GoogleReturnNavigationTests` covers accepted Settings destinations and six rejected
external/fragment/traversal/alias cases.

Generated evidence: ignored `artifacts/schema-validation/results.json`,
`artifacts/page-recovery-e2e/`, and Maven `backend/target/surefire-reports/`.
The final execution report records commands and remaining limits. Historical
case documents retain their original specification-time Not Run statements;
this matrix is the G1 execution overlay, not a blanket pass for CFG/SRH families.
