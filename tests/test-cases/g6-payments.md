# G6 Payment and Ticket acceptance

Requirements: SRS ID-15/16/17, BM15/16/17, QD36–44, PAY-01/02,
TCK-01, NFR-01/03/06/07; ADR 0003/0005/0008/0014/0016/0018/0020.
Use fixed loopback `g6_tests` and an authenticated external fake provider.
Do not execute mutations on a development/live database.

| Case | Preconditions and steps | Expected / verification |
|---|---|---|
| G6-01 | Methods disabled; enable FAKE in test, then prod; request PAYPAL LIVE | No client environment choice; fake unavailable in prod; live rejected; unit |
| G6-02 | Configure server USD quote; purchase 250000 VND | Original VND retained, 10.00 USD at fixture rate 0.00004; source/time retained; unit/native |
| G6-03 | Live owned hold; two concurrent Pay requests and repeated key | One Attempt/dispatch, immutable amount/key/reference, same deadline; native two-session |
| G6-04 | Other Customer/anonymous/Staff or missing CSRF; forged totals/environment | Server authorization, ownership and CSRF; browser fields never set quote; API |
| G6-05 | FAILED then retry before/at deadline; replay old request | New Attempt only before deadline; same hold; old key returns original failure; API/native |
| G6-06 | Fake result with incorrect amount/currency/Booking/Attempt/order/environment/capture; invalid authentication | Rejected audited event, no confirmation/Ticket; API/native |
| G6-07 | Verified SUCCESS, concurrent callback/query/replay | One inactive successful Attempt, one collection, all seats BOOKED, one encrypted recoverable QR and complete purchase snapshot; native |
| G6-08 | Ticket key unavailable or injected local write failure during confirmation | Whole confirmation rolls back; reconcile same captured operation later, no new charge; native |
| G6-09 | FAILED/CANCELLED/UNKNOWN/PENDING and expired hold | FAILED retains original hold; authoritative cancel releases; UNKNOWN protects; timeout queries/cancels by capability; no refund without capture; native |
| G6-10 | Expire and release; late SUCCESS with all seats available / one held or booked elsewhere | All-or-none reacquire or durable reversal, no seat stealing or partial Ticket; native |
| G6-11 | Late SUCCESS, changed/removed captured screening, concurrent workers | No amended-screening purchase; one system reversal intent/key; UNKNOWN queries same operation; native |
| G6-12 | Browser opens checkout, Pay/reload, failure/retry, confirmed Ticket | Seat-only price; server method/QR/hosted checkout; no raw card fields; recover same Attempt; TestCafe |
| G6-13 | Configured SePay Test Mode and PayPal Sandbox credentials | Credentialed create/query/callback/capture/refund smoke, separately reported; never inferred from fake |
| G6-14 | Encode minimum/maximum and random Attempt UUIDs; replay code; create SePay Test Mode incoming transaction with transfer content containing `MT` plus 25 uppercase base36 characters and no explicit provider `code` | 27 total characters, reversible full UUID, QR/order reference agree; provider extracts exact code and returns expected test account/amount; unit plus credentialed Sandbox query |
| G6-15 | Deliver an authenticated payment webhook with matching provider evidence while the active Ticket QR key is missing, then restore the key and replay twice | Failed issuance rolls back local state, including the capture, Booking confirmation and Ticket. Replay reconciles the same Attempt and commits one collection and one Ticket |

Execution results are recorded in the delivery report, not inferred from this case list.
