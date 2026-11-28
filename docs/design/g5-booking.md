# G5 Booking runtime

Booking owns seat allocation and immutable purchase snapshots. Scheduling supplies
published future screenings through its contract; Venue supplies physical seat
labels. Identity supplies the current principal. No cross-module repository access.

CUSTOMER-only GET `/api/v1/showtimes/{id}/seats` returns the real Hall's seats,
AVAILABLE/HELD/BOOKED or SELECTED for this principal's live holds, current selection
limit, owned live holds and database serverTime. It does not expose other owners.
Responses use no-store. URL seat lists and prices have no authority.

The real-ID selection page uses this endpoint. Demo navigation remains a separate
preview. Payment integration belongs to G6.
