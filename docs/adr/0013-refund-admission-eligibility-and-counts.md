# Preserve pending refunds while admitting the unblocked group

Status: accepted by the project owner on 2026-11-17, resolving D06 in the [SRS alignment plan](../planning/srs-alignment-plan.md). This clarifies SRS ID-19/BM18/QD46–51 and ID-21/BM20/QD54–57, UC-17/18/26, and extends ADR 0003/0009/0012 for refunds. Scope is documentation; G7/G9 application/UI/database implementation remains pending.

A new Customer refund request is eligible only before the first accepted admission of its Booking (`admitted_count = 0`), in addition to the other payment/ownership/cutoff rules. Once anyone has been admitted, reject new requests, even for apparently unused seats. Staff continues to confirm a group count, not seat identities per check-in; no mapping of previously admitted people to seats is invented.

A refund request successfully recorded before the first admission remains processable when a later group uses unblocked rights. Do not reject that existing request solely because the Booking now has admissions. Requested seats remain blocked; unblocked rights can be used subject to the normal staff/Showtime/window checks. Existing request retries return the original result rather than becoming fresh requests; replay cannot create another refund. Other eligibility and provider checks still apply, and D09 cutoff/version details are recorded in [ADR 0016](0016-settings-refund-cutoff-history-and-routes.md).

Let `N` be the original purchased-seat count, `A` the cumulative number actually admitted, `R` the number of seats whose approved refunds completed successfully, and `B` the number of distinct seats blocked by unresolved refund requests. Immediately usable remaining admissions are:

```text
E = N - A - R - B
N = A + R + B + E, with all counts nonnegative
```

`N` and original seat/price snapshots remain historical purchase facts. `A` only increases on an accepted real check-in; refunds do not create or erase admissions. Completed and blocked seat sets must not overlap or be double-counted across requests. Creating a new request validates zero admissions and reserves its distinct eligible seats/budget atomically against check-in; all changes to `A`, `R`, `B`, rights and relevant audit must preserve the invariant. If first check-in commits first, a competing new refund is rejected. If a request commits first, check-in is limited to `E`.

Example: five seats, request two before any entry (`N=5,A=0,R=0,B=2,E=3`). Admit three: `E=0` but the two blocked rights are still awaiting resolution, so the Ticket must not be permanently marked USED/locked merely because it has no immediately usable admissions. Display that it is awaiting refund and admit no additional people. If the request is rejected before dispatch or safely closed unsuccessfully under ADR 0012, remove its block: `E=2`; the same QR can serve those two people if still within the check-in window. No extension of the window is granted.

If that two-seat refund completes instead, change `B=2,R=0` to `B=0,R=2` consistently with ADR 0012's release and revocation; `E` remains zero. All three retained purchased admissions have actually been consumed, so the Ticket is USED. With no refund or block, the original `A=N` rule is unchanged. A full successful refund leaves no admission rights but is a refunded purchase, not a fictitious check-in/USED event. Refund processing must never inflate `A` or fabricate a Staff admission audit to produce a status. Exact persisted status fields/provenance are implementation design; distinguish temporary refund blocking, actual consumption, completed refunds and time-window expiry.

The single Ticket/QR remains the identity for the Booking; partial refunds do not require per-seat QR codes or a new Ticket. Readers, Staff preview, confirmation and persistence must all use the same authoritative entitlement model through module contracts. The current SQL `check_in_ticket`, Ticket guards and `MyTickets` reader only use original count minus admitted count and require G7/G9 alignment. Admission requests remain atomic/idempotent; retries of previously accepted requests return the original result without re-admitting anyone. Online no-refund flows and D03 whole-present-group counter admission keep their existing rules; this decision does not authorize cash/counter refunds or change D05 release timing.

Planned acceptance: [RAD-01–16](../../tests/test-cases/refund-admission-rights.md), all Not Run. Subsequent D09 numeric/cutoff/version policy is recorded in ADR 0016; admission arithmetic and first-entry eligibility remain unchanged.
