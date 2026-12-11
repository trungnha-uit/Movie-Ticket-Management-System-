# Checkout frontend

Status: G6 real checkout uses owned Payment Attempts and server-enabled methods;
the separate demo interface remains a preview without purchase authority.

The owned Customer checkout follows [Figma ticket-checkout, node 2:565](https://www.figma.com/design/HL8cQZrvg0Sk0MJksdVs16/SE113?node-id=2-565).
Secure Payment uses selectable cards for server-enabled methods, with the white
Booking Summary card and gold purchase action on the right on desktop. The summary
stacks below payment on small screens and displays captured Showtime details,
physical seat labels, concessions and the server's VND total. Concession
Upgrades lets Customer add or remove items until the first Payment Attempt.
Each change returns the new server total and revision. There is no service fee.
PayPal collects card details on its hosted page. Booking recovery, provider
checkout and attempt-status actions are available on the same screen.

Layout correction 2026-11-30: the real Movie Showtime, seat-selection and Booking
checkout routes share `CustomerBookingPage`. Since the application root has a fixed
viewport height and hides overflow, this shell owns vertical scrolling and clears
the fixed SiteHeader. Scoped styles cover filters, seat legends, actions and
hold/payment cards; a wide Hall scrolls horizontally inside its seat map on mobile.
The Customer and Staff pickers align the physical seat rows with the Screen in
the same scroll container. In Customer seat selection, **Hold seats and continue
to payment** appears before existing holds and opens checkout after the server
returns `HELD`. An anonymous visitor sees a sign-in prompt that returns to the
same Showtime. The header's Showtimes & Tickets action restores the Showtime's
movie, date, Location and Cinema when those details are available.
Browser acceptance: BKG-UI-01–03 in
[page recovery cases](../../tests/test-cases/page-recovery.md).

Owner visual correction 2026-11-30: restore Movie Showtime from
[SE113 Movie Showtime, node 2:125](https://www.figma.com/design/HL8cQZrvg0Sk0MJksdVs16/SE113?node-id=2-125): full-width banner, poster and
attributes on the left, synopsis/date shortcuts/grouped Hall times on the right.
This supersedes the generic Showtime presentation from the layout correction;
real APIs, ownership, prices and the shared scrolling fix remain intact.
Detailed reference files are cached locally in ignored `docs/figma/`.
Further owner refinement: Location is selected in the header, dates only through
the day tiles (today or later in Vietnam), and the filter row contains just the
Cinema selector. See [G4 public UI rules](g4-scheduling.md).

G6 update 2026-11-30: `/ticket-checkout?booking=...` reads the original Booking,
enabled methods and latest Attempt. Pay submits only method/request identity,
never price/environment/FX/card details. Bank QR comes from the stored provider
checkout; FAKE QR is visibly test-only. Refresh/polling query authoritative status;
FAILED permits a new Attempt on the same hold, UNKNOWN offers reconciliation,
SUCCESS links to the original Ticket/QR, and reversal states explain resolution.
An uncertain submission persists its request UUID and method before dispatch,
freezes the method and recovers the server Attempt after reload. The payment
request includes the quoted concessions revision. Price comes from the server's
captured VND seat and concession amounts. PayPal hosted-checkout
code is configuration-gated; the owner deferred its acceptance. See
[G6 runtime](g6-payments.md) and [verification](../reports/g6-implementation.md).

G5 update 2026-11-28: real-ID selection confirms a server-owned atomic hold.
`/ticket-checkout?booking=...` restores its original total/settings/deadline, offers
refresh and safe explicit end, and collects no demo fees/extras/card fields. A
real Showtime URL without a Booking cannot become a demo checkout. See
[G5 contract](g5-booking.md) and [executed evidence](../reports/g5-implementation.md).
The descriptions below retain their demo-only scope; real payment follows the G6
update above and cannot be initiated from a demo selection.

Live checkout uses the online price, pickup and refund rules in ADR 0024.
The demo below illustrates its own prices and sample fee. Real payments use the
server menu and captured seats with a service fee of zero.
[Online concession decision](../adr/0024-online-concession-purchases.md)

The fixed 1–10 selection below describes the current demo. The approved target is [ADR 0008](../adr/0008-versioned-booking-scheduling-settings.md): system-wide Admin settings, with the limit/duration captured at successful Booking hold creation and preserved through checkout/retry. G1 must replace the fixed demo limit with the server-supplied applicable policy; this documentation update does not implement that integration.

The Payment feature renders checkout for a valid demo screening and 1–10 selected seats. Concession selections update the booking summary and total. Checkout does not ask for Customer name; when integrated, ticket identity must come from the authenticated Customer rather than an editable checkout field.

Selecting Credit or debit card reveals Card Number, Expiration Date, and Security Code. Card number accepts 13–19 digits, expiration accepts a valid current/future month in `MM / YY` format, and security code accepts 3–4 digits. These are demo form checks, not provider authorization. Continue is enabled only after all card fields satisfy those checks. Inputs remain in the current DOM only; they are not copied into React state, URLs, browser storage, logs, or requests. Switching to E-wallet unmounts and clears the card inputs. Returning to Credit requires valid input again.

Selecting E-wallet does not display a QR. Continue to Payment first opens a confirmation dialog showing the Movie, Seats, Payment Method, and Total Bill. Cancel, Close, or Escape returns to checkout without showing a QR. Only Confirm & Continue reveals the QR banking panel in the dialog. Closing the QR dialog resets the confirmation step; continuing again requires confirmation of the current total. The same confirmation step precedes the card preview.

The SVG is rendered locally with [qrcode.react](https://github.com/zpao/qrcode.react). Its payload is explicitly marked `DEMO_ONLY_NOT_A_PAYMENT` and includes the displayed VND total, so it cannot initiate a bank transfer. No bank account or transfer destination is invented. An integrated version must display the configured Payment Provider's payment-attempt QR and amount, obtained from the backend.

Confirmation and preview do not create a seat hold, Payment Attempt, successful payment, Booking confirmation, or Ticket. Real card collection must use provider-hosted fields/tokenization; server-authoritative holds, payment attempts, idempotency, verified callbacks, and outcome reconciliation remain governed by `AGENTS.md` and PAY-01/PAY-02.
