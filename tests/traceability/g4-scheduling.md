# G4 requirement mapping

Owner filter refinement 2026-11-30: G4-10 is covered by
`public-showtimes.test.js` (5 cases, mocked transport): Cinema-only filter,
header Location synchronization, Cinema/page reset, invalid/past URL dates at
Vietnam midnight, future year rollover, plus existing availability/retry checks.
These five cases and all three `booking-layout.test.js` cases passed; frontend
lint/build passed. The real-backend G4 browser selectors were updated to use the
header/day tiles, but that native suite was not rerun for this UI-only change.

Owner visual restoration 2026-11-30: Figma SE113 node 2:125 supplies the Showtime
banner, columns, date shortcuts and Hall time cards. BKG-UI-01 checks responsive
geometry/date changes in `booking-layout.test.js`; `public-showtimes.test.js`
covers filtering/retry and independent availability/real IDs within a grouped
Hall card. Design details are cached locally in ignored `docs/figma/`; the tracked
[checkout design](../../docs/design/checkout-frontend.md) links the source.
Restoration verification: frontend lint/build passed; three booking layout cases
and three public Showtime cases passed using mocked API transport. Banner/header
clearance and date selection were checked on desktop/mobile; no live provider or
database mutations are part of this UI evidence.

| Requirement | Contracts / implementation | Cases |
|---|---|---|
| ID10 / BM11 / QD25-27 / UC22 | Showtimes, ScreeningMovies, ScreeningVenues, ScreeningInventory, BookingSettings | G4-01-07 |
| ID11 / BM12 / QD28-29 / UC12 | PublicShowtimes + ScreeningAvailability; Movie details and real-ID handoff | G4-08/09 |
| ID04 | Spring ADMIN authorization and CSRF | G4-03 |

Items 1-2 evidence: G4IntegrationTests (6 pass), G4PersistenceTests (1 native
contention/exclusion pass), g4-live.test.js (2 real-backend workflows), frontend
lint/build. CFG11-13 boundaries and retained-buffer editing are covered through
the actual Admin API. Contract details are in [G4 design](../../docs/design/g4-scheduling.md).
QD27 G4-06/07 now use native API protection and independent-connection transaction
tests in G4IntegrationTests/G4PersistenceTests, including actual deadline expiry
and captured historical Movie preservation. AdminBookingsTests verifies the owning
contract composition. G4-08/09 use three new native HTTP cases and two real-backend
browser cases in g4-live.test.js. Public-showtimes.test.js adds two mocked transport
failure/filter checks. Final execution counts and the G5 hold boundary are recorded
in [G4 report](../../docs/reports/g4-implementation.md).
