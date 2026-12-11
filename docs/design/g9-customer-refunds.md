# G9 Customer refund runtime

A Customer opens My Tickets, selects purchased seats, enters a reason and
submits one request. The server returns the captured cutoff and seat prices
for guidance. Eligibility is decided by the database at submission using the
owned confirmed online purchase, verified capture and no previous admission.
V4 locks the Booking and Ticket against first entry, keeps selected seats
BOOKED and reserves their original value and admission rights. Request replay
precedes fresh cutoff and admission checks. My Tickets uses the same rights
view as Staff preview and confirmation. Customers can track requests from the
refund history in the account page.

Admin reviews Customer requests on `/admin/refunds`. A reason, request key
and observed audit version accompany a decision. A request valid before first
entry remains reviewable after entry and after the captured cutoff. Rejection
restores only its rights and keeps booked seats. Approval enables manual
confirmation. See the [G9 OpenAPI contract](../api/g0-openapi.json).

## Manual confirmation

Select **Record manual refund** to see the amount and currency to transfer.
After transferring the money outside the app, enter the actual transfer
reference and time in Vietnam and select **Confirm manual refund**. The server
checks the approval, capture, refund quote and receipt. V20 records the
confirming Admin and transfer details. The same transaction posts the VND
financial event, revokes the matching Ticket rights, and releases the selected
seats. An identical retry records the transfer once.

Existing open requests with a previously recorded Payment Reversal require
reconciliation of the original operation before further external action. The
manual confirmation UI blocks these records. Apply V20 after V19.
[ADR 0025](../adr/0025-manual-customer-refunds.md).

See [G9 verification](../../tests/traceability/g9-customer-refunds.md).
