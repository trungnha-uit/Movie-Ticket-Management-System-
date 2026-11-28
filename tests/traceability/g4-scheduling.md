# G4 requirement mapping

| Requirement | Contracts / implementation | Cases |
|---|---|---|
| ID10 / BM11 / QD25-27 / UC22 | Showtimes, ScreeningMovies, ScreeningVenues, ScreeningInventory, BookingSettings | G4-01-07 |
| ID11 / BM12 / QD28-29 / UC12 | Public Scheduling query + Booking availability | G4-08/09 (remaining item 4) |
| ID04 | Spring ADMIN authorization and CSRF | G4-03 |

Items 1-2 evidence: G4IntegrationTests (6 pass), G4PersistenceTests (1 native
contention/exclusion pass), g4-live.test.js (2 real-backend workflows), frontend
lint/build. CFG11-13 boundaries and retained-buffer editing are covered through
the actual Admin API. Contract details are in [G4 design](../../docs/design/g4-scheduling.md).
QD27 G4-06/07 now use native API protection and independent-connection transaction
tests in G4IntegrationTests/G4PersistenceTests, including actual deadline expiry
and captured historical Movie preservation. AdminBookingsTests verifies the owning
contract composition. Public G4-08/09 remain planned, not Pass. Final item 3 counts
and limitations are recorded in [G4 report](../../docs/reports/g4-implementation.md).
