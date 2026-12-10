# G5 acceptance cases

Sources: SRS ID12–14, BM13–14, QD30–35, UC13/27; business rules 8–14;
ADR0008/0016/0018/0020; CFG05–10/14. Use disposable native PostgreSQL.

| Case | Acceptance | Verification |
|---|---|---|
| G5-01 | Real physical seats, current states, only principal's live hold restored; no buyer leaks | API/DB + browser |
| G5-02 | Atomic selection, duplicate/foreign/over-limit rejected; no partial hold | API/DB |
| G5-03 | Same-seat and overlapping multi-seat races have one winner | Native sessions |
| G5-04 | Identical request replays same Booking; changed payload conflicts | API/DB |
| G5-05 | Server deadline, price and policy snapshots survive changes and reload. Owned checkout returns assigned seat labels and keeps the captured start time after a permitted Showtime edit. | API/DB + browser |
| G5-06 | Worker expires unattended holds; repeats/restarts safe; unresolved payments retained for reconciliation | Native DB |
| G5-07 | Explicit end checks ownership, replay safe; no release of paid/uncertain purchase | API/DB |
| G5-08 | FAILED keeps seats/deadline; UI recovers 401/conflict/network loss using original operation and Booking | API/DB + browser |

Run status is recorded per layer in the delivery report, not inferred from this specification.
