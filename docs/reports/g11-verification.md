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

## NFR-04 / NFR-05 isolated test workload

On 2026-12-10, `node tests/test-data/run-g11-booking-load.mjs` ran 50 verified
Customers with different authenticated session cookies on the same 100-seat
Showtime. It sent ten synchronous waves of 50 availability requests, followed by
one concurrent two-seat hold per Customer. PostgreSQL 17.12 used a maximum of
100 connections. Spring's pool was limited to 10. The local host had 20 logical
processors and 23.7 GiB RAM. The measured window was 12:06:11.287–12:06:13.775 UTC.

| Operation | Samples | p50 | p95 | p99 | Maximum |
|---|---:|---:|---:|---:|---:|
| Availability | 500 | 108 ms | 181 ms | 203 ms | 216 ms |
| Hold | 50 | 689 ms | 846 ms | 864 ms | 864 ms |

Zero requests failed. PostgreSQL verified 50 Bookings, 50 distinct owners, two
historical seat lines and two matching active allocations per Booking. The
result applies to this controlled fixture and does not establish production
latency or capacity. Evidence is in ignored `artifacts/g11-load/results.json`.
