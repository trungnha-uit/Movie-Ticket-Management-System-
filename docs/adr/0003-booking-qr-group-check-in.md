# Use one Booking QR with cumulative group check-in

Status: accepted by the project owner on 2026-10-08.

Each confirmed Booking has one Ticket and one QR covering all purchased seats, so groups arriving together or separately can use the same code. Each staff-confirmed check-in consumes only the actual admitted count; the QR becomes fully used and locked when the cumulative count equals the purchased-seat count. This replaces the previous first-successful-scan rule and avoids requiring separate QR codes for each seat.

Refund extension accepted 2026-11-17: [ADR 0013](0013-refund-admission-eligibility-and-counts.md)
defines immediately usable rights as original purchases minus actual admissions,
successfully refunded seats and unresolved refund blocks. The rule above remains
unchanged for purchases without refunds/blocks. A temporary zero caused by blocks
is not USED/permanent lock; successful refunds revoke rights without fabricating
admissions. Single Ticket/QR and count-based group admission remain unchanged.

Tickets enforces the remaining allowance atomically through its application contract. Check-in requests are idempotent, accepted admissions are auditable, and excess counts are rejected without consuming admissions; staff can confirm a smaller group within the remaining allowance. QR regeneration remains a separate open decision in DB.md.
