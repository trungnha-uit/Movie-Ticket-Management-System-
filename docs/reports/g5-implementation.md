# G5 implementation evidence

Each numbered delivery corresponds to one checklist item and one commit.

1. Real seat map and principal-only live hold restoration: native PostgreSQL / Spring
   integration initial map, physical IDs/labels, anonymous and Staff rejection PASS
   (1 test). Frontend build and lint PASS. Runner: `node tests/test-data/run-g5-checks.mjs`.
   Evidence in ignored `artifacts/g5-e2e/`. No live DB or provider operation.

2. Atomic confirmation and replay use the installed V3 request identity and V10
   screening gate. Native tests cover duplicate/foreign/over-limit selection,
   all-or-none rollback on a conflicting member, unchanged replay, changed-payload
   conflict, owned hold restoration and simultaneous multi-seat acquisition.

3. Confirmation/owned read return the server observation and captured policy,
   price and deadline. Real seat selection confirms through CSRF and displays a
   server-based countdown. Native snapshot test changes all settings and verifies
   unchanged replay/read, exact original duration and inaccessible-owner rejection.

4. Scheduled keyset expiry and owned, naturally idempotent explicit end. Native
   cases cover expiration, repeated runs, resale after expiry, end ownership/replay,
   FAILED retention and CREATED/PENDING/UNKNOWN release protection. Historical-time
   fixtures bypass only immutable Booking snapshot preparation within the disposable
   DB, then restore the trigger and flush all actual consistency constraints; no
   production clock override or arbitrary sleep. Provider reconciliation remains G6;
   uncertain attempts are retained, never declared failed.

5. Account-scoped unresolved request recovery, definitive conflict correction,
   401 sign-in return, owned Booking checkout and safe explicit end. No real-ID
   checkout can fall back to demo/card/fee data. OpenAPI and G4 boundary assertions
   now describe the implemented routes.

Final verification (2026-11-28, Windows / Java 21 / native PostgreSQL 17.12 Docker,
disposable loopback g5_tests and g5_browser_tests; Chrome headless 158):

| Layer | Result |
|---|---|
| G5 Spring HTTP/transaction/native concurrency | 11 tests, zero failures/errors/skips |
| Backend unit/security regression | 166 tests, zero failures/errors/skips |
| Real backend G5 TestCafe | 4 passed: max/deselect, reload/end; anonymous/URL tampering; conflict correction; lost response/reload/replay |
| G5 browser final DB state | 4 original Bookings: 3 HELD, 1 CANCELLED; every allocation consistent, no duplicate on lost response |
| Real backend G4 TestCafe regression | 4 passed, including Admin scheduling and public-to-authenticated G5 boundary |
| Frontend | build and lint PASS; Vite retains a bundle-size advisory |
| Generated contracts/schema | OpenAPI 58 operations reproducible; empty DB target still V1–V11; diff whitespace check PASS |

Commands: `node tests/test-data/run-g5-checks.mjs --backend-only`, the same with
`--unit-regression`, `node tests/test-data/run-g5-e2e.mjs`,
`node tests/test-data/run-g4-e2e.mjs`, `npm.cmd run build:frontend`,
`npm.cmd run lint:frontend`, and both generated-artifact builders with `--check`.
Logs, JSON results, screenshots and DB final-state evidence are ignored under
`artifacts/g5-e2e/` (G4 regression retains its own artifact directory).

No source migration or live database change. Applied V1–V11 remain untouched.
The browser loss test injects a client transport failure after a real server commit;
it does not claim provider/network outage testing. G6 must implement provider
query/cancel/reconciliation and all payment outcomes; expired uncertain attempts
remain protected until that verified decision. No live SePay/PayPal result, actual
Ticket issuance, G8 counter-online race, p95/50-session load or G11 recovery target
is claimed. Deploy only against an inspected schema containing the prerequisites.
