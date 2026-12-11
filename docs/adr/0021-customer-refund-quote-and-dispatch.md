# Allocate captured provider minor units and persist refund dispatch

[ADR 0025](0025-manual-customer-refunds.md) supersedes dispatch for Customer refunds. The captured currency allocation still applies, and existing dispatch evidence remains available for reconciliation.

Implementation decision under ADR 0009, 0012, 0013 and 0016.

Customer refund accounting retains each selected seat's original VND price.
For the provider command, allocate the immutable captured provider amount
over original seats ordered by seat ID. Each seat receives the change in the
rounded cumulative provider amount. The sum of disjoint seat allocations equals
the original capture if all seats are refunded. It is independent of request
order and cancellation of an unresolved request. A selection whose provider
amount is zero cannot create a monetary request. Existing Payment Reversals
keep their original quoted amount.

Review writes the existing refund request and an immutable decision key. The
observed audit version arbitrates competing decisions. Approval leaves rights
blocked. A separate Payment operation claims and durably records dispatch
before calling the provider. A lost response or crash can leave the operation
uncertain. Recovery queries the same reference or a supported operation key.
A provider with insufficient evidence retains the refund block and reservation.

The application treats authenticated, scoped provider evidence as the source
of completion. One transaction records the Payment result, applies the V4
rights/seat transitions and recognizes original VND. A verified final failure
may restore only the request's blocked rights. The Admin UI records the review
and triggers reconciliation using the original provider operation.

See the [runtime contract](../design/g9-customer-refunds.md).
