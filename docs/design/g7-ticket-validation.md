# G7 My Tickets and Staff check-in

My Tickets reads the authenticated Customer's confirmed Booking and original
Ticket. Server time governs the inclusive Cinema window and the 720-hour
Showtime history cutoff. The Ticket keeps its original purchase snapshot and
recoverable QR. Both readers use the V4 admission rights view.

## Staff workflow

The staff dashboard at `/staff` lists published Showtimes at the assigned Cinema
with an open window or a start within the next 24 hours. It also lists Showtimes
whose configured opening offset makes check-in possible further in advance.
The selected Showtime opens `/staff/checkin?showtime=<id>`. A keyboard-mode QR
reader can enter the code with Enter. Staff can also type or paste the code, or
upload a PNG, JPEG or WebP image of up to 10 MB. The browser decodes the image
locally and sends the decoded code to the existing preview endpoint. Staff
confirms the group count separately.

The SE113 file has no dedicated Staff check-in or My Tickets screen. Staff reuses
the dark sidebar, light workspace and teal actions of the Framewise design.
My Tickets builds on the existing Lumière account page. See
[SE113 Framewise](https://www.figma.com/design/HL8cQZrvg0Sk0MJksdVs16/SE113?node-id=121-1031).

## HTTP contract

| Method and path | Request | Response |
|---|---|---|
| GET `/api/v1/staff/showtimes` | Staff session | `cinema`, `serverTime` and `showtimes` with IDs, Movie, Hall and window timestamps. Unassigned staff receive an empty list with a null Cinema. |
| POST `/api/v1/staff/check-ins/preview` | `showtimeId`, `qrToken` and CSRF | `ticketId`, `showtimeId`, `result`, `rights`, `opensAt`, `closesAt`, `observedAt`. Unknown/unpaid QR and wrong Showtime expose no Ticket ID or rights. |
| POST `/api/v1/staff/check-ins` | `showtimeId`, `qrToken`, positive int32 `count`, CSRF, and UUID `Idempotency-Key` | `requestId`, `ticketId`, `result`, per-group `admittedCount`, captured `remainingAdmissions`, `processedAt`. |

The two POSTs keep the QR in the body and successful API responses specify
`Cache-Control: no-store`. Confirmation outcomes use the original SQL codes
such as `ACCEPTED`, `EXCEEDS_REMAINING`, `WRONG_SHOWTIME` and `FULLY_USED`.
Preview also returns `VALID` or `PARTIALLY_USED`. Rejected confirmations expose
no Ticket ID or remaining count. A key reused with different input returns
HTTP 409. Staff ID and operation time come from the session and database.

Confirmation holds a shared lock on the active Staff assignment. It checks the
selected Showtime's Cinema through Scheduling and Venue. The established
`check_in_ticket` operation serializes on Booking and Ticket, recalculates rights
and the inclusive window, and writes the audit in the same transaction. SQL
confirmation guards require verified payment evidence for a confirmed online
Booking and preserve seats as BOOKED. The V14 trigger captures the remaining
allowance on each accepted log in that transaction. Preserved pre-V14 logs
can return null for the original remaining allowance.

Deploy V14 after the installed V1 through V13 schema, before enabling the Staff API.
No separate browser data grants are required. Staff with no assignment must be
provisioned through the existing backend-controlled assignment records.
Counter sales and refund commands are G8 and G9.

See [G7 verification](../../tests/traceability/g7-ticket-validation.md).
