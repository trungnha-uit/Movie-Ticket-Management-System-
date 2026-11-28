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

Remaining work at this commit: frontend recovery and browser verification.
