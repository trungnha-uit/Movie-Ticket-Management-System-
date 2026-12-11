# Release refunded seats only after verified refund completion

[ADR 0025](0025-manual-customer-refunds.md) supersedes the provider confirmation requirement for Customer-requested refunds. The atomic seat-release and rights rules below continue to apply.

Status: accepted by the project owner on 2026-11-17, resolving D05 in the [SRS alignment plan](../planning/srs-alignment-plan.md). This clarifies SRS ID-21/BM20/QD55–57 and UC-18: “after Admin approval” is a prerequisite, not permission to release seats immediately on approval. Release also requires authoritative provider confirmation that the approved refund succeeded. Scope is documentation; implementation remains G9.

For Customer-requested refunds under ADR 0009, requested seats remain BOOKED and blocked from check-in while awaiting review and while an approved refund is processing or uncertain. They are not AVAILABLE for resale. Admin approval, creation of a reversal row, a browser flag, a provider acknowledgement or a timeout does not establish completion.

After Admin approval and verification of the successful refund's identity/reference, amount, currency and authenticity, the application records completion, converts the reserved refund amount into completed-refund accounting, revokes the corresponding original Ticket rights and releases exactly those seats to AVAILABLE in one consistent database transaction through module contracts. Original purchase/payment/Ticket/audit history remains intact. Partial refunds leave unrelated seats/rights unchanged; full refunds leave no admission rights from the refunded purchase. Repeated callbacks/reconciliation must not perform these effects twice or affect a later Booking that acquired a released seat.

Provider error, timeout, PENDING or UNKNOWN keeps the request in processing/reconciliation, with the seat/admission block and reserved budget intact. A reported failure alone does not authorize automatic closure or restoration. Do not issue a new potentially duplicate refund command while an earlier outcome is unresolved; query/reconcile the original operation/reference instead, according to provider capabilities.

If the request is rejected before a refund operation is sent, or it is closed unsuccessfully after authoritative evidence proves that no money was refunded and no outstanding operation can still succeed, remove only that request's admission block and budget reservation consistently. The seats remain BOOKED for the original purchase; they do not become AVAILABLE. Record the evidence, decision and reason. Restored admission rights remain subject to ordinary Showtime/window checks; closure does not extend admission or guarantee entry after closing. If no safe conclusion is available, retain reconciliation rather than fabricate success or restoration.

Provider money movement is external to the database transaction. If successful refund verification is followed by an application persistence failure, recover by durably reconciling the same operation and retrying the local completion transaction, not by sending another refund. Publish no new resale availability before the local Ticket-right/seat/completion changes commit together.

This decides release and unsuccessful-closure behavior, not post-partial-check-in eligibility or the detailed remaining-admission model (D06), refund cutoff/configuration/version (D09), cash/counter refund authorization, arbitrary Admin refunds, or email notifications. The physical seat states stay AVAILABLE/HELD/BOOKED; the refund admission block is separate from a Seat Hold. Exact persisted state names and provider-specific evidence mechanisms remain G9 design. Planned acceptance cases: [RSL-01–12](../../tests/test-cases/refund-seat-release.md), all Not Run.

Subsequent decision: D06 was resolved by [ADR 0013](0013-refund-admission-eligibility-and-counts.md).
It leaves this release rule unchanged, disallows new refunds after first entry,
preserves valid pre-entry requests and defines refund-aware admission counts.
Subsequent D09 policy/cutoff decisions are recorded in [ADR 0016](0016-settings-refund-cutoff-history-and-routes.md); no cash/counter refund permission is introduced.
