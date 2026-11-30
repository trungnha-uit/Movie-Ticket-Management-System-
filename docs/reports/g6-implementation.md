# G6 Payment application delivery — 2026-11-30

Subsequent persistence deployment: [V6–V13 installed on Supabase](../database/supabase-deployment-2026-11-30.md)
as migration 20261130093955. The no-live-rollout statements below describe the
application delivery run; provider/application acceptance limits still apply.

Scope: SRS ID-15/16/17, BM15/16/17, QD36–44, PAY-01/02 and TCK-01;
NFR-01/03/06/07 consistency checks, ADR 0003/0005/0008/0014/0016/0018/0020.
The owner deferred PayPal and asked not to test SePay webhooks through localhost.
This report covers completed application code, fake-provider acceptance and the
separate SePay transfer-code smoke. It does not claim complete provider/live
acceptance, deployment, G7 admissions or G9 Customer refunds.

## Delivered behavior

Booking composes source contracts, serializing the Scheduling gate → Booking →
Attempt → ordered seats. Payment persists immutable quote/key/identity before
dispatch and claims the external operation once outside the local transaction.
Repeated/concurrent Pay recovers the single active Attempt. FAILED retries use a
new Attempt on the same Booking, price, settings and original deadline. Server
configuration chooses provider/environment/conversion; browser totals are ignored.

Authenticated webhook hints trigger an independent provider status query. The
result checks Booking/Attempt/order/capture, provider amount/currency/environment,
known state and capture occurrence time. Rejected and deduplicated evidence cannot
confirm a purchase. SUCCESS commits its event, inactive Attempt, original-VND
collection, confirmed Booking, all BOOKED seats and exactly one Ticket together.
Ticket QR uses random 32-byte material, SHA-256 hash, AES-256-GCM ciphertext and
external versioned key. The snapshot includes purchased screening, Movie, Cinema,
Hall, seats, buyer, Booking ID and original VND total. No admission is fabricated.

FAILED retains the hold; authoritative CANCELLED releases the unpaid allocation;
UNKNOWN remains reconciliation work. PENDING timeout queries/cancels according to
capability. A timed-out inactive Attempt never becomes active again from UNKNOWN.
Late capture reacquires the complete selection only if available and the captured
screening is still unchanged/published. Another buyer's HELD/BOOKED seats are
preserved. Otherwise a durable unique system reversal records the captured money;
uncertainty queries that same operation without another refund. Verified completion
records the refund fact and unfulfilled Booking resolution atomically.

The real checkout reads owned Booking/latest Attempt and enabled server methods,
shows provider QR/test QR, recovers after reload/lost response, polls/refreshes
status, offers FAILED retry, explains uncertain/reversal states and links confirmed
purchases to their original Ticket. Submitted method and request UUID are persisted
together and frozen during uncertainty. Only captured seat prices are payable;
the real purchase collects no extras, service fee or raw card credentials. The
separate demo preview has no authority to create purchases. The PayPal hosted
adapter remains configuration-gated scaffold, outside this acceptance scope.

## Commits by plan item

| Item | Commit / delivery |
|---|---|
| G6.1 provider capabilities/adapters | `26e4d34`; PayPal scaffold not accepted |
| G6.2 immutable Attempts/Pay serialization | `f9d0a3c` |
| G6.3 callback authentication/evidence | `863ed8a` |
| G6.4 atomic purchase and encrypted Ticket | `0bb148f` |
| G6.5 non-success outcomes/worker | `cbfa153` |
| G6.6 late capture/system reversal | `9067a5c` |
| SePay MT code compatibility/smoke | `ec04109` |
| G6.7 real checkout/recovery/final verification | Delivered with this report's commit |

V12 adds write-once dispatch/reference/checkout evidence. V13 preserves original
VND for full system reversals despite provider FX rounding. V1–V11 are unchanged;
`current_db.sql` is regenerated from V1–V13 for empty databases only. No migration
was applied to the hosted Supabase database. Existing installations still require
inspection, backup and rehearsal before missing subsequent migrations in order.

## Actual verification

Build/test baseline: `ec04109` plus the changes committed with this report.
JDK 21, Chrome 158 on Windows 11, local PostgreSQL in `movie-ticket-g1-tests`,
fixed loopback databases `g6_tests` and `g6_browser_tests`. Synthetic fixtures only;
fake-provider suites explicitly disable configured SePay/PayPal methods. No live
database, card or real bank movement is used by these suites.

| Layer / command | Actual result |
|---|---|
| `node tests/test-data/run-g6-checks.mjs` | PASS: 17 native/API/transaction tests + 2 provider configuration/code tests; backend packaged |
| `node tests/test-data/run-g6-checks.mjs --unit-regression` | PASS: 168 backend unit/security tests, no failure/error/skip; integration/persistence/live-DB smoke excluded |
| `node tests/test-data/run-g6-e2e.mjs` | PASS: 3 real-backend TestCafe workflows, no skip |
| Browser/native final-state reconciliation | PASS: 3 Bookings, 4 Attempts, 4 external create calls, 2 confirmed Bookings and 2 Tickets |
| `node tests/test-data/check-database-alignment.mjs` | PASS: 64 isolated PostgreSQL-engine checks, V1–V13 empty target and populated V1+V2 upgrade; 45 tables |
| `npm.cmd run lint:frontend` | PASS |
| `npm.cmd run build:frontend` | PASS; Vite reports a bundle-size advisory over 500 kB |
| Generated schema/OpenAPI and `git diff --check` | PASS: reproducible schema, 60 operations with valid references/unique IDs/CSRF metadata, no whitespace error |
| Credentialed SePay Test Mode code/create/read | PASS: one 10,000 VND simulation; exact automatic `MT` + 25 extraction. See [separate report](g6-sepay-code-smoke.md) |
| SePay webhook → application Booking/Ticket E2E | NOT RUN; localhost test skipped at owner's request |
| PayPal Sandbox approval/capture/refund smoke | DEFERRED by owner |

Native checks exercise concurrent Pay/SUCCESS, ownership/CSRF, immutable quote
and reference guards, forged provider fields and callback authentication, FAILED
retry/replay, all non-success outcomes, expiry/SUCCESS race, late capture against
available/held/booked seats and amended screening, UNKNOWN reversal recovery,
original-VND FX accounting and confirmation rollback after injected Ticket failure.
Browser checks cover successful QR/payment/Ticket recovery, FAILED retry then
UNKNOWN recovery on the same deadline, and lost Pay response surviving reload
without another provider create. SQL upgrade checks do not substitute for native
concurrency; native checks do not prove external provider behavior.

Evidence is ignored: `artifacts/g6-e2e/{maven,unit-regression,schema}.log`,
`testcafe-results.json`, `database-final-state.json`, `g6-confirmed-ticket.png`,
and `artifacts/g6-sepay-smoke/`. Source test cases/mapping are
[G6 cases](../../tests/test-cases/g6-payments.md) and
[traceability](../../tests/traceability/g6-payments.md).

## Remaining limits

- SePay cancel/refund capabilities remain unverified and disabled in this adapter.
  Unfulfillable capture stays audited UNKNOWN/REVERSAL_PENDING for reconciliation;
  this does not grant a new manual refund-completion permission.
- Lost PayPal create/refund responses without provider reference require recovery
  of the same operation. No blind redispatch, expired-idempotency-window assumption
  or new refund key is used. Credentialed PayPal acceptance is deferred.
- Complete external callback delivery, deployed secure transport/cookie/proxy
  behavior and hosted migration rollout are not proved by fake/local checks.
- G7 history/admission readers, G8 counter sales, G9 Customer refunds, G10 reports
  and G11 operational/load targets retain their independent scope and status.
