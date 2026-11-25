G2 update 2026-11-25: profile mutations now enforce Customer-only at the service.
Admin/Staff menus omit Edit profile; direct `/account` shows read-only account text
with no profile form or Customer ticket requests. Prior pending notes below are historical.

# Customer account and My Tickets

Target update 2026-11-17: [ADR 0010](../adr/0010-counter-bookings-cash-and-staff-cinema.md) authorizes a separate Staff counter-sale/print workflow for G8. The currently deferred/disabled Staff dashboard described below is implementation status, not a permanent business prohibition. Counter buyer details are separate from Customer accounts; counter printing must not reuse or bypass the principal-owned My Tickets endpoint. No Staff UI or profile behavior was changed in this documentation update.

The header's Customer icon opens `/account`; anonymous visitors go to login
with their current page preserved as the return destination. Target decision
2026-11-17, D04 ([ADR 0011](../adr/0011-customer-profile-and-password-reset-roles.md)):
Admin and Cinema Staff menus have no Edit profile action, and direct navigation
must not provide them an editable profile form. Session identity may still support
their role display and workspace navigation; Admin retains its dashboard link
(`/admin`). The current code still exposes Admin/Staff edits and must be aligned
in G2. Historical decision (2026-10-25): defer the Staff
dashboard; its dropdown entry is disabled and labelled Coming soon, without linking
to an unimplemented route. The dropdown closes on navigation, outside click,
focus leaving it, or Escape; Escape returns focus to the account icon.
While the session check is pending, the icon shows a disabled loading indicator.
Only a confirmed 401 from Identity makes it a sign-in link. Network/server errors
or malformed responses show a retry button instead of treating the user as signed
out. Each page navigation checks the current session, and superseded responses
cannot overwrite a newer session result. No browser-stored role authorizes access.
The page reuses the existing
SiteHeader, cream background, brown/gold accents, serif headings, Tailwind utilities
and responsive layout. Account and ticket errors are shown independently.

## Profile (ID-05)

G0 policy update 2026-11-18: [ADR 0019](../adr/0019-email-change-verification-and-session-policy.md)
and [target HTTP contract](g0-http-contracts.md) define separate verified email
change (six digits/ten minutes/five attempts, sixty-second resend), preserving
the refreshed initiating session and revoking other sessions/old reset tokens.
This is G2's target; the current profile form described below still does not change email.

Identity exposes authenticated `GET /api/v1/identity/profile` and CSRF-protected
`POST /api/v1/identity/profile` with `{fullName, phone}`. Owner decision (2026-11-17,
D04) replaces the 2026-10-25 editing rule: only authenticated active Customers
may update their own name and phone; Admin/Staff mutations must be rejected at
the backend even when called directly. No profile role is inferred from a UI menu.
The principal determines the account ID; clients cannot select another account or
change its role, status, email or password through this endpoint. Names are trimmed,
required, and limited to 150 characters; phone is optional and validated server-side.
The current session is refreshed to the updated account version after saving;
other sessions follow the existing account-version invalidation rule.

Email is displayed read-only. Verified email change remains a separate ID-05
workflow and is not implemented by this form. Updates preserve identity, provider
links and historical Booking/Ticket snapshots. Admin and Staff must have no editable
profile form; Customer ticket content and requests remain omitted for those roles.
Their Forgot password eligibility is also removed under ADR 0011: only eligible
Customers can request/redeem recovery tokens. Existing code and executable tests
still exercise the old permissions; this document does not implement the G2 change.

## Tickets (TCK-01/02)

`GET /api/v1/tickets/mine` requires CUSTOMER and returns `{serverTime, tickets}`
with `Cache-Control: no-store`. It takes no Customer ID from the browser.
Tickets obtains confirmed Booking IDs and seat counts from `CustomerBookings`,
screening start/Hall from `TicketScreenings`, and each Cinema's configured check-in
offsets from `TicketVenues`. Each application contract reads only its own module's
tables. Tickets reads its own immutable details/customer-name snapshots.

Each ticket includes its ID, Booking ID, details, start, opening/closing instants,
purchased/admitted/remaining counts, status and recovered original `qrToken`.
Details use `movie` (title string or `{title}`), `cinema` (name string or `{name}`),
`seats` (string array), numeric `price`, and ISO `currency`; V1's required
`showtime` and `booking_id` snapshot fields remain present in stored records.

`USED` means all admissions are consumed. `EXPIRED` means server time is strictly
after that Cinema's closing instant. `PARTIALLY_USED` retains admissions and the
same QR; other eligible tickets are `VALID`. Used/expired QR panels are gray and
muted, with explicit text labels. Both check-in boundaries remain inclusive.
The page polls every 30 seconds and on focus; expiry uses server time plus elapsed
monotonic browser time between refreshes. These visual states do not authorize
admission; the Ticket Validation backend remains authoritative.

Refund-aware target (D06, 2026-11-17): [ADR 0013](../adr/0013-refund-admission-eligibility-and-counts.md)
requires displaying original purchases N, actual admissions A, completed-refund
seat count R, unresolved blocked count B and immediately usable `E=N-A-R-B` from
the authoritative backend. The existing reader/status/response currently only
supports the no-refund model; G7/G9 must extend its contract and UI. E=0 with B>0
shows awaiting-refund restrictions, not USED/permanent lock. Safe block removal
restores those rights on the same QR subject to the usual window; successful
refunds remove rights without fabricating admissions. All retained admissions
consumed is USED, while full successful refund is separately identified. Opening
the page/QR consumes nothing. New refund requests are denied after A>0, but
valid requests recorded before first entry continue alongside unblocked entry.

Accepted D09 target [ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md):
all upcoming Tickets remain visible regardless of purchase age, including through
the inclusive Cinema check-in window. Once past that window, normal history uses
Showtime start plus 30×24 hours, including the exact boundary; after it, omit but
never delete records. Display eligibility does not grant admissions or clear refund
state. Current `MyTickets` still filters by issuance time and requires G7 alignment;
the UI must follow authoritative server time and the same source Showtime timing.

QR recovery uses the V1 ciphertext fields, never the lookup hash as a QR value.
`TICKET_QR_KEYS` is a backend-only JSON map of key version to Base64-encoded
32-byte AES key. Ciphertext is a 12-byte random IV followed by AES-256-GCM encrypted
token and 128-bit tag; key-version UTF-8 bytes are authenticated additional data.
The recovered token's SHA-256 must match `qr_token_hash`. Keep old versions during
key rotation and keep keys out of Git, database and frontend variables. The ticket
issuer must use this same format and a fresh random IV per encryption. Missing,
wrong or corrupt keys leave ticket details visible with `QR unavailable`; the
reader does not generate replacement credentials or issue new tickets.

Checkout remains a payment preview and does not issue tickets. Real ticket issuance
and staff check-in endpoints are outside this read/profile change. Empty accounts
show an empty state rather than fabricated purchased tickets.

## Verification

Backend: `IdentityProfileTests`, `MyTicketsTests`, `TicketQrTokensTests`; opt-in
`IdentityIntegrationTests` covers persistence, CSRF and session refresh. TestCafe
`account.test.js` uses deterministic mocked API responses for profile editing,
QR states, filters, mobile width and anonymous redirects. The current source also
covers Admin/Staff profile-save success under the superseded design; those
expectations are stale for D04. G2 must replace them with denied writes/no edit UI
while retaining dropdown/workspace/session regressions and Customer editing.
`IdentityProfileTests` and the integration role-update cases likewise require
Customer-only success and Admin/Staff denial under [IAR-01–12](../../tests/test-cases/identity-role-boundaries.md).
`account-session.test.js` holds Identity responses until after
the profile click to reproduce the pending-session redirect regression, and checks
error/malformed-response retry, confirmed anonymous access and logout. Run the UI suite with
`npm run test:e2e:pages`; it also retains the existing page-recovery scenarios.
Real PostgreSQL Identity tests use only the documented isolated `identity_tests`
database. No test sends real mail or purchases tickets.
