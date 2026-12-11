# G8 counter sales

G11 adds read-only Payment and Ticket lookup under Staff Sales. A Staff member
enters the exact Booking reference. The backend verifies the current assignment
against the Cinema of the captured screening for both online and counter purchases.
It returns only Booking state, whether a verified collection was recorded, and
whether a Ticket exists. This endpoint reads local records without calling the
provider and exposes neither customer details nor Ticket QR. Counter printing and
online check-in continue through their existing scoped endpoints.

Admin selects a Cinema for a Staff member in Users. The assignment version is
the latest assignment audit ID. A concurrent change returns HTTP 409 and the
dialog can reload the current assignment. The Assigned Cinema column displays
the current Cinema for each Staff account. Counter actions use the authenticated
Staff member's current Cinema. Historical purchases keep their original Cinema
and Staff independently of later assignments.

The Staff workspace shares the Admin sidebar and header layout, including Back
to cinema and an access notice with the current workspace's role. The account
footer puts Change password above Sign out. The Staff sidebar links to Overview,
Sales, Create Booking and Check-in. The header shows the current section and
opens the sidebar on narrow screens.

## Counter purchase

Staff opens `/staff/create-booking` and selects an eligible published Showtime,
available seats, buyer name and contact, and cash or bank transfer. The buyer
has no application account. The seat picker uses the same Screen alignment,
seat states and legend as Customer seat selection. Booking uses the same ordered seat locks, captured
settings, deadline and server prices as online acquisition. Counter creation
uses the inclusive Cinema check-in window, including the interval after start.
The request ID replays the original hold for the same creator and buyer details.

`/staff/bookings` lists Counter Bookings for the currently assigned Cinema and
resumes a Booking by ID. The Staff member can end an unpaid hold, subject to
Payment's existing release protection. A lost hold response can be recovered
from the scoped Sales list or retried with the original key while the form is open.

Cash confirmation records the server-derived amount, authenticated cashier,
currency, request ID and database collection time. The cash receipt, financial
source fact, confirmed Booking, BOOKED seats and issued Ticket commit together.
The prod Spring profile records cash receipts as LIVE. Other profiles use TEST
and their receipts are excluded from actual report totals. Cash uses no
provider Attempt or synthetic provider callback. A failed local confirmation
rolls back the local transaction. If physical cash has already changed hands
and the hold is no longer payable, staff must resolve that cash outside this
flow. The application keeps the original Booking and avoids a second sale.

Bank transfer uses the configured G6 bank-transfer provider. The external fake
provider is a test-only fallback when enabled outside prod. Staff can start or
refresh an Attempt. Only verified provider evidence can confirm the purchase.
Late results use G6 fulfilment and reconciliation rules.

## Printing and admission

The Ticket action displays the original Ticket ID, QR, purchaser and contact,
Movie, Cinema, Hall, time, captured seats and price under the walk-in designation.
The browser print layout excludes workspace controls. Printing or repeating the
action has no mutation. If a QR key is temporarily unavailable, the ticket page
can be reloaded to recover it.

A separate action confirms the entire paid group. It derives the Showtime,
original QR lookup and purchased count from the paid Counter Booking. The G7
operation rechecks its Cinema window, records the audit and replays by key.
The database rejects a partial accepted Counter admission. Payment and printing
do not extend the admission window.

API routes are in the [generated OpenAPI](../api/g0-openapi.json). Apply V14 and
V15 in order after V13. V15 backfills original Counter Cinema from the captured
Hall revision, preserves historical timestamps and guards cash consistency and
whole-group admission. The same migration preserves the original Cinema for
financial facts on late counter transfer results. No data access is granted to
browser database roles.

See [CTR verification](../../tests/traceability/g8-counter-sales.md).
