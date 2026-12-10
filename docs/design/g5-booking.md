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

POST `/api/v1/bookings/holds` requires CUSTOMER, CSRF and UUID Idempotency-Key;
JSON contains only showtimeId and distinct physical seatIds. Identical replay returns
the existing Booking, including after expiry, before fresh eligibility checks.
Changed selection or another actor's key conflicts. The existing V3 globally unique
creation_request_id stores the key; no migration is required.

Acquisition locks request identity, Scheduling's shared mutation gate, settings
pointer, Showtime and selected seats ordered by UUID. It validates current server
time, publication, current limit, Hall membership and AVAILABLE state. Booking,
historical booking_seats and every allocation commit together. V3 captures policy
and deadline; V10 captures screening revision. Conflicts roll back the entire set.
No expired seat is stolen; expiry is a separate safe operation.

Confirmation returns `{hold,serverTime}`. Hold includes Booking ID, physical seat
IDs, original total/currency, deadline, settings version and captured max/hold/refund
values. Owned GET `/api/v1/bookings/{id}` restores the same record (404 for another
owner) and includes a checkout summary with the Movie, Cinema, Hall, start time
from the captured screening revision, and ordered physical seat labels. Browser
countdown uses a server-time observation plus elapsed monotonic
time; reaching zero grants no client authority over allocations or payment.

`HoldExpirationWorker` is enabled by default, polling every 5s after a 10s initial
delay (`booking.expiration.*`). Batches scan expired HELD Booking IDs in UUID
keyset order, wrapping after the last page. Each Booking uses a separate transaction
and the gate → Booking → ordered seats lock order. Repeated/restarted/multiple
workers recheck under locks; a failure rolls back and retries next scan. No browser
close event is required. Original purchase rows and seat-price history remain.

POST `/api/v1/bookings/{id}/end` requires CUSTOMER ownership and CSRF. It is naturally
idempotent by Booking ID. Unpaid live holds become CANCELLED, expired holds EXPIRED;
repeated ended requests return the current record. Confirmed/uncertain purchases
cannot be ended through this API. Payment's `HoldPaymentSafety` contract, called
under the Booking lock, permits release only without CREATED/PENDING/UNKNOWN/SUCCESS
attempts. FAILED alone retains the hold before timeout and permits expiry afterward.
The unresolved attempt itself plus expired Booking remains durable G6 reconciliation
work; no provider query/cancel is invented. G6 must resolve that work outside long
DB transactions before authorizing uncertain-payment release.

The browser stores only an unresolved confirmation's request UUID and physical
seat IDs in sessionStorage, scoped by server-returned Customer ID and Showtime.
It persists before dispatch, freezes that payload during uncertainty and reuses
the key after reload. Storage failure leaves in-memory retry available; server
ownership, replay and allocation checks remain authoritative. A definitive 400/409
refreshes availability/limit and permits a new selection; a 401 offers safe sign-in
return navigation. Network/timeout/503 errors retain the original operation.
Owned live holds expose Resume Booking links. `/ticket-checkout?booking=...` reads
only the server purchase, keeps the deadline on reload and provides refresh/end.
It does not collect card details or show demo payment/extras/fees. G6 enables actual
payment on that same Booking; FAILED alone never creates another Booking/deadline.

Runtime routes replace the G0 target POST `/bookings` and POST `/{id}/release`
with POST `/bookings/holds` (200 for creation/replay) and POST `/{id}/end` (natural
Booking-ID idempotency, no extra key). Generated OpenAPI marks only these four
implemented operations `implemented-g5`; unrelated G6/G8/G11 contracts remain targets.
