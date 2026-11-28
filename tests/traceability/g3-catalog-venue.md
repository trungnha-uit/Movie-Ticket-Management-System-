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
