# G0 application contracts

Design baseline: 2026-11-18. SRS 2.0 / Use Case 2.0, owner decisions D01–D10,
[architecture](software-structure.md), [ADR 0018](../adr/0018-g0-application-contract-ownership.md).
Names below are **new application interfaces to implement**, not existing Java APIs.
No G1–G11 implementation or acceptance pass is implied.

G1 update 2026-11-19: `BookingSettings` is implemented in Booking; its current,
capture and change methods use the existing version/pointer persistence.
[Settings design](booking-settings.md) records the runtime API/UI and evidence.
Other interface names below retain their G0 target status.

## Ownership

| Capability / public interface | Owner | Owned data / responsibility | Consumers |
|---|---|---|---|
| `BookingSettings` | Booking | `system_setting_versions`, `current_system_settings`; atomic optimistic publication, coherent version reads | Scheduling, Booking workflows, Admin |
| `StaffAssignments` | Identity | `staff_cinema_assignments`, assignment audit; authenticated active Staff and current single Cinema | Counter sale, Payment cash confirmation, Tickets printing |
| `VenueContext` | Venue | Hierarchy, physical seats/layout, Cinema admission offsets | Scheduling, Booking, Validation |
| `ShowtimeContext` | Scheduling | Publication, Movie/Hall/Cinema context, start/end, captured buffer, mutation guards | Catalog, Booking, Tickets, reporting |
| `BookingPurchases` | Booking | Bookings, original seat/price snapshots and physical Showtime seat allocation | Payment, Tickets, refund/report composition |
| `PaymentOperations` | Payment | Attempts/events, immutable provider quotes, cash receipts, reversals/events, `financial_events`; verified capture/refund facts and budget reservations | Booking orchestrators, reporting |
| `CustomerRefunds` | Booking | `refund_requests`, request seats, review audit; orchestrates eligibility, review and completion | Customer/Admin endpoints, reconciliation worker |
| `TicketRights` | Tickets | Ticket identity/QR/purchase display and authoritative N/A/R/B/E projection, refund block/revocation operations | Refunds, Validation, My Tickets |
| `TicketAdmissions` | Tickets | Atomic admission consumption through shared Booking/Ticket serialization; accepted admission facts | Validation, reporting |
| `TicketValidation` | Ticket Validation | Preview/confirm facade and check-in audit; no independent admission counter | Staff endpoints |
| `CounterSales` | Booking | Buyer/channel/creator history and orchestration of acquisition/confirmation | Staff endpoints |
| `BookingReports` | Booking | External inputs/revisions, report periods/allocations/snapshots; reads Payment source facts and accepted admission facts | Admin reports/Excel |

The reporting capability is hosted inside Booking; it is the “Reporting” owner
named in ADR 0015, not an additional runtime module. `financial_events` belongs
to Payment and is not manually recreated from CONFIRMED Bookings. Refund seat
claims belong to CustomerRefunds; Tickets projects B/R through that contract,
without copying independent counters. Payment owns captured/completed/reserved
money even when its SQL guard currently computes reservations from refund rows.
Physical SQL cross-table guards do not authorize cross-module Java repository reads.

Scheduling may call `BookingSettings`; that interface never calls Scheduling.
Booking workflow implementations compose Scheduling/Payment/Tickets contracts;
those source contracts do not call the orchestrators back. Keep read/write ports
narrow and separate composition from source implementations to avoid bean cycles.
`shared` holds only technical time/security/error/ID utilities.

## Interface inputs and results

All writes receive a server-resolved actor, request identity and transaction context;
never accept Customer/Staff/Admin identity or an authoritative clock from JSON.
Queries return immutable DTOs, stable IDs, version and server observation time;
never expose repositories, JPA objects, credentials, QR hashes or ciphertext.

| Interface operation | Inputs | Result / failure contract |
|---|---|---|
| Settings `current`, `change` | Admin, expected version, four positive int32 values | Version + values + actor/time; stale version conflicts; whole update or none |
| Assignment `resolve`, `assign` | Staff principal; Admin + target Staff/Cinema + expected version | Current assignment/version; unassigned/wrong role denied; preserve original sale audit |
| Showtime `forPurchase`, `manage` | Showtime ID; Admin command/version | Coherent published schedule/context; archived Movie, overlap, HELD/PENDING/confirmed mutation guards |
| Purchase `hold`, `release`, `purchase` | Principal, Showtime ID, distinct physical seat IDs, request ID | All acquired with captured config/prices/deadline, or none; conflict identifies unavailable selection without buyer data |
| Payment `start`, `status`, `verifiedOutcome` | Booking ID, method; trusted adapter evidence | Single active Attempt, stable operation/key and immutable quote; outcome and verification evidence |
| Refund `request`, `decide`, `complete`, `safeClose` | Owned Booking + distinct seats + reason + request ID; Admin decision; internal verified evidence | Original request on identical replay; changed payload conflicts; no arbitrary Admin cancellation |
| Rights `read`, `block`, `completeRefund`, `removeBlock` | Booking/Ticket, request seat claim, operation ID | One projection of N/A/R/B/E and rights status; nonnegative, disjoint blocks/completions |
| Admissions `confirm` | Staff, QR, selected Showtime, positive count, request ID | Original accepted result on replay; atomic actual count/audit, no seat-to-person mapping |
| Counter `create`, `confirmCash`, `print` | Current assigned Staff, Showtime/seats/buyer; payment request ID | Window-scoped hold; cash receipt/confirmation; same Ticket/QR print, no admission effect |
| Reports `draft`, `recordInput`, `close`, `export` | Admin, period/Cinema/method filters; source/revision; expected version | VND source trace/completeness; immutable snapshot/version; XLSX same snapshot/filters |

## Transactions and state transitions

1. Hold: lock current settings/version and requested seats in stable ID order;
   validate server time and acquire all or roll back. Capture 10/10/15/180 initial
   defaults only through the applicable version, with checked int32/time arithmetic.
   Existing records keep snapshots/deadlines on retry/edit. Seats remain only
   AVAILABLE/HELD/BOOKED; all BOOKED means Sold Out, all HELD does not.
2. Payment: persist attempt and dispatch identity before any external call. Dispatch
   outside the local transaction. Verified SUCCESS records Payment evidence/fact,
   Booking CONFIRMED, seats BOOKED and one encrypted Ticket/QR atomically. FAILED
   retains the original hold; CANCELLED releases according to authoritative outcome;
   UNKNOWN reconciles; PENDING timeout checks/cancels according to verified capability.
   Late SUCCESS reacquires every seat only when AVAILABLE, never another hold;
   otherwise Payment starts system reversal independently of Customer/Admin requests.
3. Refund request: serialize on original Booking then Ticket, lock relevant claims
   and money budget; recognize replay before fresh eligibility. Check ownership,
   verified capture, A=0, strict server cutoff and distinct eligible seats; reserve
   money and block rights atomically. Review does not release BOOKED seats. Admin
   rechecks the existing request without reapplying new-request cutoff/A=0 to a
   valid pre-entry request. Record approved intent before external dispatch.
4. Verified refund completion: same operation, one local transaction through Payment,
   Tickets and Booking contracts records refunded money, converts B to R and releases
   only original-owner seats. Local failure rolls everything back; recover the same
   external operation, never send money twice. UNKNOWN retains B/budget/BOOKED.
   Pre-dispatch rejection or proven safe unsuccessful closure removes only its
   B/reservation; original seats stay BOOKED. Purchase N/prices and actual A persist.
5. Check-in: same Booking/Ticket lock order as refunds, authoritative current Cinema
   window inclusive, E=N−A−R−B. Accepted actual count and audit commit together;
   preview cannot reserve entry. Replay returns original result after authorization
   without a new window test/effect. Pending-zero is not USED; a full refund is not
   fabricated entry. Counter print/reprint never changes A; whole present group
   check-in is a separate confirmation, revalidating its own window.
6. Reports: source modules publish verified facts with immutable source IDs, original
   VND, environment and occurrence/verification times. Reporting owns recognition,
   not collection. Close ended complete months under consistent cutoff/version and
   locks against source/input ingestion; unresolved operations block closing.
   Late evidence uses open original period or one adjustment on the first day of
   next open month. Closed snapshots remain immutable; export reads the same version.

All participating local write contracts join the outer transaction (`REQUIRED`);
no independent commit or async seat/right completion. Database guards may implement
atomic multi-table logic, but one designated owning adapter invokes each function;
other modules consume its contract. G1/G5–G10 must demonstrate native multi-session
lock order, rollback, deadlock retry and replay before acceptance.

## Decisions and remaining dependency gates

D01/D09 → Settings; D02/D05/D06 → CustomerRefunds/Payment/TicketRights;
D03 → CounterSales/StaffAssignments; D04 → Identity; D07/D08 → BookingReports;
D10 → cross-module retention export through the source contracts. All ten have
accepted owner decisions; no new refund/counter permission follows from placement.

Provider refund/query/cancellation capabilities remain G6/G9 evidence gates.
Email-change challenge/session details are resolved by [ADR 0019](../adr/0019-email-change-verification-and-session-policy.md);
G2 implementation remains pending. Infrastructure
operator/storage/schedule/key recovery remain G11 owner configuration gates.
G0 OpenAPI must identify any such unresolved operation rather than invent policy.
See [requirement mapping](../../tests/traceability/g0-contract-mapping.md).
