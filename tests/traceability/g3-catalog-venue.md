# G3 requirement mapping

| SRS / BM / QD / UC | Modules / contract | Cases |
|---|---|---|
| ID06, BM07, QD16-18, UC19; ID04 | Catalog AdminMovies / Scheduling MovieSchedules | G3-01-05 |

[Cases](../test-cases/g3-catalog-venue.md) separate API/database results from browser
and live deployment evidence. Four native integration tests cover the five initial
case groups. No live database mutation is performed by this delivery.

ID07 / BM08 / QD19-20 / UC11: PublicCatalog -> G3-06/07, G3IntegrationTests,
g3-live.test.js. Five native integration tests and 17 existing Catalog checks pass;
one real-backend browser workflow passes. Cache regression is check-admin-prefetch.mjs.

ID08/09, BM09/10, QD21-24, UC20/21: VenueManagement, VenueController and
VenueManagementRepository -> G3-08/09, G3IntegrationTests and g3-live.test.js.
Location filtering composes VenueManagement.hallsAtLocation and
MovieSchedules.moviesInHalls -> G3-10. No Movie-Location source state is stored.
