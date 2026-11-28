# G0 requirement → contract → acceptance mapping

2026-11-18 design mapping. SRS IDs below are SRS 2.0 IDs, not reused legacy backlog
IDs. Contract names refer to [G0 design](../../docs/design/g0-application-contracts.md).
Mappings do not change case run results. Planned suites remain **Not Run** until
their specified API/UI/provider/concurrency scope is executed.

| SRS ID | BM | QD | UC | Application contract | Acceptance specification / verification |
|---|---|---|---|---|---|
| 01 | 01–02 | 01–04 | 01–03,05 | Identity registration/verification | [Identity](../test-cases/identity.md); existing backend + TestCafe regression |
| 02 | 03 | 05–07 | 04–06,08 | Identity sign-in/link/logout | [Identity](../test-cases/identity.md); Google link G2 |
| 03 | 04 | 10–12 | 07 | Identity recovery | [IAR](../test-cases/identity-role-boundaries.md), ID-T22; deny old Admin token |
| 04 | 03,09–12,18 | 08–09 | Protected UCs | Server actor/role contracts | IAR, CFG-03, CTR-02/03; security/CSRF/ownership |
| 05 | 05–06 | 13–15 | 09–10 | Identity profile/email change | IAR, [ACC](../test-cases/customer-account.md), [ECH-01–12](../test-cases/email-change.md); G2 implementation pending |
| 06 | 07 | 16–18 | 19 | Catalog management + ShowtimeContext | [CAT-A](../test-cases/admin-movies.md), [G3-01–05/13–15](../test-cases/g3-catalog-venue.md) |
| 07 | 08 | 19–20 | 11 | Catalog query + ShowtimeContext | [G3-06/07/10](../test-cases/g3-catalog-venue.md), [page recovery](../test-cases/page-recovery.md) |
| 08 | 09 | 21–22 | 20 | VenueContext | [G3-08/09/11](../test-cases/g3-catalog-venue.md); CTR-03/05, VAL windows |
| 09 | 10 | 23–24 | 21 | Venue layout + ShowtimeContext | [G3-08/09/12/13](../test-cases/g3-catalog-venue.md); NFR-08 |
| 10 | 11 | 25–27 | 22 | ShowtimeContext + BookingSettings | [CFG-11–15](../test-cases/booking-scheduling-settings.md); G4 mutation cases to add |
| 11 | 12 | 28–29 | 12 | ShowtimeContext + BookingPurchases | G4/G5 Sold Out versus HELD cases to add |
| 12 | 13 | 30–31 | 13 | BookingPurchases availability | CFG-08/10; TestCafe + server validation |
| 13 | 14 | 32–34 | 13,27 | BookingPurchases hold/release | CFG-05–09, CTR-06; G5 expiry cases to add |
| 14 | 14 | 35 | 13,27 | BookingPurchases atomic acquisition | CTR-06, CFG-14; native multi-session race |
| 15 | 15 | 36–38 | 14 | PaymentOperations start/status | CFG-06; G6 attempt/quote/replay cases to add |
| 16 | 16 | 39–42 | 15 | PaymentOperations verifiedOutcome | G6 all outcomes/late SUCCESS/security cases to add |
| 17 | 17 | 43–44 | 15–16,27 | TicketRights issuance/CounterSales print | [CTR-07–13](../test-cases/counter-bookings.md); G7 issuance cases to add |
| 18 | 17 | 45 | 16 | TicketRights history | [SRH](../test-cases/settings-refund-history-and-routes.md), ACC; boundary + upcoming/open window |
| 19 | 18 | 46–51 | 26–27 | TicketValidation + TicketAdmissions | [VAL](../test-cases/ticket-validation.md), [RAD](../test-cases/refund-admission-rights.md); count/window/races |
| 20 | 19 | 52–53 | 27 | CounterSales, StaffAssignments, PaymentOperations | [CTR-01–16](../test-cases/counter-bookings.md); cash/transfer/print/separate entry |
| 21 | 20 | 54–57 | 17–18 | CustomerRefunds, PaymentOperations, TicketRights | [REF](../test-cases/customer-refunds.md), [RSL](../test-cases/refund-seat-release.md), RAD, SRH |
| 22 | 21 | 58–59 | 23 | BookingSettings | CFG-01–16, SRH-01–09; version/domain/migration |
| 23 | 22–23 | 60–68 | 24–25 | BookingReports + Payment/admission facts | [RPS](../test-cases/reporting-price-sources.md), [REP](../test-cases/reporting-recognition-and-closing.md); source/closing/Excel |

NFR-01/02 map to Payment authentication/Identity credential contracts; NFR-03/06
to acquisition/attempt/request idempotency; NFR-04/05 require measured load and
50 independent sessions; NFR-07/08 to historical references/layout locks. DI-03
maps to [BTR-01–20](../test-cases/backup-and-long-term-retention.md) and source
export/recovery contracts in G11. CO/RB/UI/HI/CI checks remain G11, using the
business rules and test plan; this functional mapping does not claim their
complete per-clause traceability or executed coverage.

G0 acceptance checks: every SRS functional ID has a named owner/interface;
all QD01–68 are represented; all D01–D10 have accepted decisions and dependency
gates; new HTTP operations link back to these interfaces. Missing case families
are explicit downstream deliverables, not fabricated test IDs or Pass results.
