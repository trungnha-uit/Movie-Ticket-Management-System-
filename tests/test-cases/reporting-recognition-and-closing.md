# Reporting recognition and closing acceptance cases

Baseline: owner decision 2026-11-17, [ADR 0015](../../docs/adr/0015-reporting-recognition-and-closing.md), SRS ID-23/BM22–23/QD60–68, UC-24/25. All cases are **Not Run** specifications for G10. Use isolated deterministic fixtures, never real transfers. Synthetic records marked as production-like fixtures are used only inside the isolated test database; actual-report exclusion tests separately exercise Test/Sandbox/fake flags.

| Case | Scenario | Expected result | Planned verification |
|---|---|---|---|
| REP-01 | Provider collected Nov 30; authenticated evidence is verified Dec 2; November remains open. | BM22 uses November provider occurrence, not December verification/arrival; both timestamps remain auditable. | API + DB integration |
| REP-02 | Events straddle Vietnam midnight/month end while stored timestamps are UTC. | Local-day start is inclusive and next-day start exclusive; each operation is allocated once. UI/export filters agree. | Unit + API |
| REP-03 | Authorized Staff confirms counter cash receipt; client supplies another timestamp; receipt retry follows. | Use server-recorded collection time; one receipt/collection, distinct cash source, no fabricated provider callback. | API + DB integration |
| REP-04 | Collect 500,000 VND in November; complete 200,000 refund in December. | BM22 November gross/net 500,000; December refunds 200,000/net −200,000. Approval alone changes neither completed-refund total. | API + TestCafe |
| REP-05 | Two paid Bookings of 100,000 and 300,000; repeated attempts/callbacks; separate refund-only and truly empty periods. | Count 2, average gross 200,000; replay adds nothing. Refund-only count/average 0 with negative net; empty period zero totals. | Unit + DB integration |
| REP-06 | November payment buys a December Showtime. | BM22 November collection; BM23 December A. No November ticket profit from this purchase. | API + DB integration |
| REP-07 | December Showtime has 500,000 collection and a verified 100,000 seat refund; source month open. | BM23 December A=400,000 regardless of payment/refund arrival month; pending requests do not reduce A. | API + DB integration |
| REP-08 | Documented net B already includes an external refund; costs incurred in a different month from entry. | Use documented occurrence/incurred month, no double subtraction of B refund; input evidence trace retained. | API + TestCafe |
| REP-09 | Missing B/cost input, then explicit zero; unresolved collection/refund/reversal; current month. | Distinguish missing/zero; reject close for incomplete/unresolved/current-month conditions. Permit only ended, complete, reconciled month. | API + TestCafe |
| REP-10 | Admin closes an eligible month; Customer/Staff attempt the same action. | Admin snapshot records filters/cutoff/version/sources/actor/time; other roles denied with no mutation. | Security integration |
| REP-11 | Input correction or provider evidence races finalization. | Consistent cutoff and source set; no mixed totals/detail or ignored known unresolved item. Late evidence follows correction rules. | Concurrent DB integration |
| REP-12 | Late verified source belongs to an open month; replay ingestion. | Allocate to source month once; preserve actual date and verification date; no next-period duplicate adjustment. | DB integration |
| REP-13 | Same late source belongs to a closed month; retry correction. | Original snapshot unchanged; one sourced adjustment in next open period, linked to original month/source. Never count both source and correction twice. | DB integration + TestCafe |
| REP-14 | Refund arrives after Showtime month's profit snapshot closed; BM22 transaction month still open. | BM22 uses refund occurrence month; BM23 uses next-open adjustment linked to closed Showtime month. Bases remain independently traceable. | Reporting integration |
| REP-15 | Re-export closed report after late correction and changes to current prices. | Original saved results/version unchanged; corrected open-period report shows separate trace. Views/exports create no adjustment or transaction mutation. | API + TestCafe |
| REP-16 | Provider date missing/untrusted, or captured late payment is unfulfilled with uncertain reversal. | Reconcile; do not invent dates, discard real capture based on Booking status, or close related unresolved report. | API + DB integration |
| REP-17 | VND purchase with foreign-currency attempt quote; exchange rate later changes; historical seat refund. | Report original VND purchase/refund values; no current-rate revaluation or mixed currency sum. B/cost inputs require VND. | Unit + API |
| REP-18 | Actual fixtures mixed with Sandbox/Test Mode/fake/demo amounts and admissions. | Actual monetary and attendance reports exclude test/demo sources; no manufactured income or live-card enablement. | Reporting integration |
| REP-19 | Ticket buys 5 seats; groups of 2 and 1 accepted in different report intervals; retries/rejected scans/prints and counter admissions included. | Popularity counts 2 then 1 by accepted check-in time, not 5 sold seats; retries/rejections/prints add zero. Include authorized counter actual admissions. | API + DB integration |
| REP-20 | Filter Cinemas/methods, archived Movie references, net loss, and export same report version. | Preserve source Cinema/method; CARD not relabeled cash/transfer. Historical Movie retained, losses not clamped; UI/export totals and source/version context match. | API + TestCafe |

Existing [ADM cases](admin-dashboard.md) cover the current overview; [RPS cases](reporting-price-sources.md) cover D07 scope/input/pricing. Neither executable suite has been changed or run by this documentation update. G10 must implement Excel output and finalize its daily adjustment presentation contract before automation can establish readiness.

Owner clarification 2026-11-18: REP-20 explicitly exercises all four BM22 method
choices CASH/BANK_TRANSFER/CARD/ALL, with actual-source exclusions retained.
Daily closed-period adjustments use the first day of the next open month as
already clarified in ADR 0015/V5. These details are resolved; execution remains Not Run.
