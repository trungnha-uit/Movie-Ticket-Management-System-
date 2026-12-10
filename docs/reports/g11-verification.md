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

## DI-03 backup and archive drill

The native drill restored encrypted data into separate PostgreSQL databases on
2026-12-10. Booking row fingerprints, 51 Bookings, 101 original seat lines and
one closed report snapshot matched the isolated source. The saved cutoff was
3.311 seconds old at the last check in the first recovery and 4.217 seconds
elapsed from drill start through database validation. This measures the fixture's
database recovery, with the application stopped and provider operations absent.

The archive copy compared the source and restored group, replayed with the same
package identity, and stayed indexed as VERIFIED with primary rows present. The
operator exported read-only data within the request deadline. Recent export
blocked a repeat transfer. A later backup resolved the archived package and held
both weekly and monthly references. A missing object failed replacement without
rotating the last verified backup. Recovery rejected a nonempty target.

Evidence: ignored `artifacts/g11-backup/drill.json`. The drill used one archived
expired Booking, one exported poster, synthetic key material and a new backup
directory. Operational RPO/RTO, post-cutoff provider and admission reconciliation,
full weekly/monthly cadence and dependency-safe primary removal remain open.

## NFR-02 credential handling

All 43 Identity tests passed on native test PostgreSQL. The registration/reset
check confirmed BCrypt verification of the stored password and email challenge,
SHA-256 storage for the reset token, and absence of the original values from the
captured application output and applicable API responses. The suite also
verified that reset tokens are single-use and existing sessions are revoked.

## NFR-01 electronic payment protection

The native G6 suite rejected unauthenticated callbacks and provider evidence with
the wrong amount, currency, environment, Booking, Attempt, order reference, or
missing occurrence time. Repeated verified callbacks recorded one successful
event. Captured logs contained neither the synthetic provider secret nor the
original QR. Checkout's browser test verifies seat-only pricing without card
number inputs. The production profile requires PostgreSQL TLS and secure
cookies. The isolated run used a loopback fake provider for request/settlement
checks, so deployed HTTPS and real SePay/PayPal acceptance remain separate.
