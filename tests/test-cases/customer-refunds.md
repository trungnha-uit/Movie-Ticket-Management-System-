# Customer refund request and Admin review acceptance cases

Baseline: owner decision 2026-11-16, [ADR 0009](../../docs/adr/0009-customer-refund-approval.md), SRS ID-21/BM20/QD54–57 and UC-17/18. These are specifications for G9, not implemented automation or executed results. All REF cases are **Not Run**. Use an isolated database and a deterministic fake Payment Provider, never live refunds.

Current result: see [G9 verification](../traceability/g9-customer-refunds.md) for
the cases run since this baseline and the remaining acceptance limits.

D05 release/uncertainty behavior was subsequently decided on 2026-11-17 in
[ADR 0012](../../docs/adr/0012-refund-completion-seat-release.md), with planned
[RSL-01–12](refund-seat-release.md). Approval alone does not release seats.

Common fixture: an authenticated Customer owns a paid Booking with five purchased seats, no admissions used, no previous refunds and a known refundable capture. The Showtime and server time satisfy captured policy under [ADR 0016](../../docs/adr/0016-settings-refund-cutoff-history-and-routes.md). A distinct Admin and Staff account exist. Amounts and currency are server-derived. Separate fixtures cover one-seat purchases and concurrent requests. Fixture eligibility is not a decision about post-check-in refunds or a new `m_refund` value.

| Case | Scenario | Expected result | Planned verification |
|---|---|---|---|
| REF-01 | Customer submits a full refund request for their own eligible five-seat Booking with a reason. | Request is recorded for Admin review; no automatic approval or completed refund is reported. Purchase/payment/Ticket history remains. Submission alone does not make seats AVAILABLE. | API + DB integration + TestCafe |
| REF-02 | Customer requests a refund for two distinct seats from the five-seat purchase. Repeat with a one-seat Booking. | Eligible subset is a partial request. A one-seat Booking only supports a full request; invalid/duplicate/out-of-Booking seat IDs are rejected without reserving money. | API + DB integration + TestCafe |
| REF-03 | Another Customer submits for the fixture Booking, or anonymous/Staff caller submits or reviews; an authorized mutation omits CSRF. | Backend denies unauthorized operations without changing request, funds, Booking, Ticket or seats. Customer may not approve their own request by supplying a role/decision. | Security + DB integration |
| REF-04 | New request concerns an unpaid/unverified payment, a Booking with A>0, fails cutoff, or client forges payment/QR/time/amount. | Backend rejects ineligible new requests without refund command/budget reservation. A request already recorded validly before first admission is not newly rejected solely for later A>0 under D06. D09 cutoff/version is specified in ADR 0016 and SRH-05-10/17-18. | API + provider fixture + DB integration |
| REF-05 | Admin opens an eligible Customer request, approves it with a reason, then the provider has no verified final result. | Revalidation and approval are auditable, with request/decision references, actor and time. UI reports approved/processing/uncertain as appropriate, not completed. Exact persisted enum names are G9 design. | API + DB integration + TestCafe |
| REF-06 | Admin rejects a pending Customer request with a reason. | Decision is auditable; no provider refund is sent. Reservations and blocks owned by the rejected request are removed consistently without changing unrelated requests or original purchase history. | API + DB integration + TestCafe |
| REF-07 | Admin tries to initiate cancellation/refund of a confirmed Booking with no Customer-originated request. | No arbitrary Admin cancellation/refund permission exists. The attempt does not modify the purchase or initiate a refund. | Security + API + TestCafe |
| REF-08 | With captured amount 500 and a completed refund of 100, one pending request reserves 150. Submit another request for 251, zero or a negative amount; synchronize competing requests over the remaining 250. | Budget checks use captured minus completed minus reserved funds and server-calculated amounts. Invalid/excess requests are rejected; concurrent successful reservations never exceed available funds. Currency matches the authoritative capture/quote model. Values are fixtures. | Concurrent DB integration |
| REF-09 | Repeat submission/approval/provider callback for the same operation, including after a lost response; race two Admin approvals. | One business effect per operation, no duplicate refund command or completed refund. Payload/key conflicts cannot change the original operation. | API + concurrent DB integration |
| REF-10 | Provider returns pending/unknown/error or a forged/mismatched completion, followed later by a verified final result. | No premature completion or blind duplicate refund command. Keep BOOKED/block/reserved budget during uncertainty. Verify reference/amount/currency/authenticity; after approval plus verified success commit completion, affected Ticket-right revocation and exact seat release consistently under D05. D06 still governs detailed admission eligibility/model. | Provider adapter + DB integration |
| REF-11 | A late successful payment cannot acquire its seats and requires a Payment reversal, without any Customer request or UC-18 Admin approval. | Existing Payment reconciliation initiates/tracks the required resolution independently; D02's Admin-review requirement does not block it. No Ticket or duplicate payment/refund effect is invented. | Payment integration |
| REF-12 | Inspect UI/API/history through submission, approval/rejection and verified completion; compare original purchase and audit records. | Distinguish request, decision, processing/uncertainty and completion. Preserve original purchase/payment/Ticket meaning and audit. No direct “cancel confirmed Ticket” shortcut or implied email-delivery success. | API + DB integration + TestCafe |

Release baseline and remaining assertions before dependent implementation:

- D05 is resolved by ADR 0012/RSL-01–12; implement approved verified-success release and safe unsuccessful closure without reopening the old approval-time ambiguity.
- D06 is resolved by [ADR 0013](../../docs/adr/0013-refund-admission-eligibility-and-counts.md)/[RAD-01–16](refund-admission-rights.md): no new requests after first admission; pre-entry requests continue with count-based, refund-aware rights. Existing VAL fixtures use R=B=0.
- D09 is resolved by [ADR 0016](../../docs/adr/0016-settings-refund-cutoff-history-and-routes.md)/[SRH cases](settings-refund-history-and-routes.md): initial and legacy-transition 180 minutes, captured at hold creation, strict pre-cutoff creation, old accepted requests continue. All Not Run.
- Refund/cancellation email notifications remain deferred. This file does not add a requirement to send email or a notification delivery test.

Trace each execution to build, environment, fixture, authoritative provider result and DB invariants. Mock UI success alone is not proof of returned funds or complete G9 behavior.
