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

Remaining work at this commit: snapshot client confirmation, expiry worker,
recovery and expanded browser verification.
