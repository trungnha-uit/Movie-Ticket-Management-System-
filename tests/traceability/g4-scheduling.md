# G4 requirement mapping

| Requirement | Contracts / implementation | Cases |
|---|---|---|
| ID10 / BM11 / QD25-27 / UC22 | Showtimes, ScreeningMovies, ScreeningVenues, ScreeningInventory, BookingSettings | G4-01-07 |
| ID11 / BM12 / QD28-29 / UC12 | Public Scheduling query + Booking availability | G4-08/09 (remaining item 4) |
| ID04 | Spring ADMIN authorization and CSRF | G4-03 |

Item 1 evidence: G4IntegrationTests (3 pass), g4-live.test.js (one real-backend
workflow pass), frontend lint/build. Contract and database details are in
[G4 design](../../docs/design/g4-scheduling.md). Remaining rows are planned, not Pass.
