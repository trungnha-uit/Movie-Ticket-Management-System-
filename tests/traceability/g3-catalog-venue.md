# G3 requirement to implementation mapping

| SRS / BM / QD / UC | Modules / public contracts | Cases and executable evidence |
|---|---|---|
| ID06, BM07, QD16-18, UC19; ID04 | Catalog AdminMovies; Scheduling MovieSchedules | G3-01-05/13-15; native HTTP, persistence races, g3-live.test.js |
| ID07, BM08, QD19-20, UC11 | PublicCatalog; VenueManagement.hallsAtLocation; MovieSchedules.moviesInHalls | G3-06/07/10; native HTTP and real browser catalog |
| ID08, BM09, QD21-22, UC20 | VenueManagement, VenueController, TicketVenues | G3-08/09/11; native HTTP/DB and real browser hierarchy/offsets |
| ID09, BM10, QD23-24, UC21; NFR08 | VenueManagement.assign; installed lifetime Hall/template/physical-seat guards | G3-08/09/12/13; native two-session contention, direct SQL guard checks, real browser locked controls |
| ID09, BM10, UC21; Venue rule 6.10 | VenueManagement.createLayout and Admin Venue seat grid | G3-15; native HTTP validation and physical-seat coordinates, real browser create and assign |
| NFR07 | Immutable Ticket purchase snapshots and retained Movie FK; V8 server-time guard | G3-04/15; historical confirmed Ticket remains identical after edit/archive |

G3IntegrationTests exercises HTTP/security and transactions against native
PostgreSQL. G3PersistenceTests exercises independent connections, observes actual
blocking through pg_blocking_pids and synchronizes to recorded start boundaries.
The browser runner starts real Spring/Vite/PostgreSQL with synthetic provisioned
actors/templates; no API mocks. check-database-alignment.mjs independently checks
V8, the generated empty target and populated legacy upgrades with PGlite.

[Cases](../test-cases/g3-catalog-venue.md), [runtime contract](../../docs/design/g3-catalog-venue.md),
[OpenAPI](../../docs/api/g0-openapi.json) and [execution report](../../docs/reports/g3-implementation.md).
UI-only page/Admin suites retain explicit mocks and provide regression evidence,
not backend integration. No live database/provider operation or G4-G11 completion
is claimed by this mapping.
