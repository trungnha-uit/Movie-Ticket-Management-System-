# G11 verification

## Recovery and workspace routes

Chrome TestCafe passed 33 cases across page recovery, Admin workspace and Staff
check-in. Recovery checks assert no purchase API mutations for missing input,
invalid seats and render failures. Canonical deep links preserve the sign-in
return path, workspace children retain their layouts, and standalone paths show
404. This run used synthetic API responses for browser coverage. Backend
authorization and Staff Cinema scope have separate integration checks.

## Staff purchase lookup and deployment fixture

The Staff Sales lookup uses the exact Booking reference and current Cinema
assignment. It reports locally verified collection and Ticket existence. A
read never triggers provider reconciliation, issues a Ticket, or consumes
admissions. The existing local-development seed supplies the venue hierarchy,
Showtimes and system settings through the backend database.

G6 passed 29 Java checks against disposable native PostgreSQL and five Chrome
tests against the real backend and a loopback fake payment provider. The lookup
was checked before collection, after cash collection, after Cinema reassignment,
and with a Customer session. The browser checked the scoped lookup after the
Staff cash purchase.
