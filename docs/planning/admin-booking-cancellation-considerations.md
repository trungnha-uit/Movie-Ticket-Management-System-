# Customer refund approval and the historical cancellation deferral

Historical owner decision, 2026-10-24: display all Bookings in Admin and defer
cancellation and cancellation email notifications. That release introduced no
Booking update action.

Owner decision, 2026-11-16 (D02): SRS ID-21/BM20/QD54–57 and UC-17/18 now authorize
Customer requests for full or partial refunds of their own paid Bookings and
Admin review/approval/rejection. This replaces the blanket ban and the deferral
for that workflow. See [ADR 0009](../adr/0009-customer-refund-approval.md).

Admin processes Customer-originated requests only; this decision grants no
arbitrary cancellation/refund of confirmed Bookings without a Customer request.
System-required payment reconciliation, including an unfulfillable late SUCCESS,
remains separate and does not require Customer initiation or UC-18 Admin review.

Submission, approval, provider processing/uncertainty and verified completion
must remain distinguishable. Preserve purchase/payment/Ticket history, record
decisions/reasons and prevent repeated actions from duplicating effects. Refund
amounts must be positive and reserve available captured funds atomically, after
subtracting completed refunds and amounts reserved for other requests.

Documentation is updated first; application/database implementation is G9.

D05 was resolved on 2026-11-17 by [ADR 0012](../adr/0012-refund-completion-seat-release.md).
Approval alone does not release seats. Keep requested seats BOOKED and blocked
through processing/uncertainty; release only after approval plus verified refund
success, consistently with refund accounting and original Ticket-right revocation.
Errors/timeouts retain blocks and reserved budget while reconciling the original
operation; do not send another potentially duplicate refund command. Rejection
before dispatch or safe unsuccessful closure removes only that request's block
and budget reservation, leaving seats BOOKED, not available for resale. Safe closure
requires evidence that no money was returned and no outstanding operation can still
succeed. Ordinary admission/window checks still apply after restoration.

Agreed implementation baseline and remaining decisions:

- D06 was resolved by [ADR 0013](../adr/0013-refund-admission-eligibility-and-counts.md)
  on 2026-11-17: new requests require no prior actual admissions; valid pre-entry
  requests continue while unblocked groups enter. Staff still records group count.
  Usable rights are E=N-A-R-B; temporary exhaustion by blocks is not USED, safe
  block removal restores rights within the unchanged window. Implement this
  agreed invariant rather than reopen the first-entry/mapping question.
- D09 is resolved by [ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md): initial/legacy-transition 180 minutes, captured at hold creation, strict pre-cutoff new requests with accepted requests continuing after cutoff.
- External provider status checks and refund/cancellation responsibilities,
  including UNKNOWN/PENDING results, captured money and late SUCCESS.
- Concrete state names/contracts and atomic seat/Ticket transitions consistent
  with those decisions. A pending request blocks requested admissions without
  making the seats available for sale.
- Refund/cancellation email content, recipient, delivery/retry behavior and
  completion notifications if later authorized; these notifications remain deferred.

Planned acceptance cases are [REF-01–12](../../tests/test-cases/customer-refunds.md).
The release/reconciliation cases are [RSL-01–12](../../tests/test-cases/refund-seat-release.md).
They are not execution evidence or a claim that refund API/UI/database exists.
