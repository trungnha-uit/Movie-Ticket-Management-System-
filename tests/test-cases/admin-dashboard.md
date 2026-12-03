# Admin dashboard acceptance cases

Overview remains the default Admin screen in the original sidebar layout.
User/Booking child routes and navigation continuity are specified in
[Admin management](admin-management.md).

D07 target: [ADR 0014](../../docs/adr/0014-reporting-scope-and-price-sources.md)
includes BM22/BM23 with external concession/cost inputs and no actual demo
fee/extras charges. [RPS-01–12](reporting-price-sources.md) covers that planned
scope; all Not Run and G10 pending. These ADM cases describe the existing
overview. ADM-10's empty Ticket metrics are not implicit zero inputs for a
complete profit report; current dashboard sums are not the final D08 basis.
Accepted [ADR 0015](../../docs/adr/0015-reporting-recognition-and-closing.md) and
[REP-01–20](reporting-recognition-and-closing.md) specify the G10 replacement:
provider-date BM22, Showtime-month BM23 ticket net, original VND, immutable close
and accepted-admission popularity. REP cases are Not Run; current executable ADM
tests remain unchanged and cannot establish compliance with that target.

| Case | Requirement | Scenario / expected result | Automation |
|---|---|---|---|
| ADM-01 | ID-02/04 | Only ADMIN sees header dashboard entry; following it opens the overview | TestCafe |
| ADM-02 | ID-04 | Anonymous direct visit redirects to login with safe admin return destination and does not request reports | TestCafe |
| ADM-03 | ID-04 | CUSTOMER and CINEMA_STAFF receive 403 at both admin URLs; report component never mounts | TestCafe |
| ADM-04 | ID-04 | Real report API returns 401 to anonymous and 403 to CUSTOMER/CINEMA_STAFF without invoking reporting | Spring MVC security |
| ADM-05 | ID-04 | ADMIN can read the uncached report; default period is 30 days; unsupported periods are rejected | Spring MVC security |
| ADM-06 | ID-04 | Report handles Vietnam midnight/month boundary and compares the immediately preceding equal-length period | Unit |
| ADM-07 | ID-04 | Confirmed purchased seats aggregate across Showtimes of the same Movie; recent status/currency are preserved | Unit |
| ADM-08 | ID-04 | Daily/Weekly selection, recent booking search, period request and mobile navigation work. On short desktop and mobile viewports, the sidebar scrolls to Showtimes, Sign out remains reachable and a successful sign-out opens login. | TestCafe |
| ADM-09 | ID-04 | API 401/403 does not display report content; API unavailable offers working retry without sample data | TestCafe |
| ADM-10 | ID-04 | Empty database returns empty series/rankings, zero totals and clear empty states | Unit + TestCafe |

See [design and commands](../../docs/design/admin-dashboard.md). Browser fixtures
mock the API; server access checks run separately against the real security chain.
