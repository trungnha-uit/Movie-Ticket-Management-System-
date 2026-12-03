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
restores only its rights and keeps booked seats. Approval starts the durable
provider workflow. See the [G9 OpenAPI contract](../api/g0-openapi.json).

## Provider reconciliation

V16 stores the initial dispatch claim on the Payment Reversal. The worker
and Admin reconciliation use the same lock order and operation key. A refetch,
timeout or failed local commit does not authorize another provider command.
The final local transaction applies the existing V4 triggers for rights,
seat release and Ticket status together with the Payment evidence and financial
event. Repeated outcomes cannot alter a later owner's allocation.

The fake provider supports querying by the original operation key and explicit
trusted final-failure evidence. PayPal Sandbox validates the refund ID, the
invoice ID tied to the operation, original capture link and quoted amount and
currency. When returned, the final update timestamp is used for provider
occurrence. A lost response without a PayPal refund ID remains awaiting
verification because the configured adapter can query only by refund ID.
[PayPal refund contract](https://developer.paypal.com/api/payments/v2/captures-refund).

The available SePay adapter verifies incoming payments. Approved SePay refund
requests retain their reservation for manual provider investigation. The UI
does not accept declarations of paid or final failure from a browser. PayPal
Sandbox and SePay actual refund movement were not exercised. No counter cash
or transfer refund authority is added. Refund email remains deferred.

Apply V14, V15 and V16 in order after V13 before deploying this release. V16
preserves prior Payment Reversal snapshots. The foreign currency allocation
and durable dispatch rule are described in [ADR 0021](../adr/0021-customer-refund-quote-and-dispatch.md).

See [G9 verification](../../tests/traceability/g9-customer-refunds.md).
