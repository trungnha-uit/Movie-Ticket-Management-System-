# AGENTS.md
# Project: Online Movie Ticket Booking Web Application

## 1. Purpose

This file is the authoritative project context for coding agents working on this repository.

Agents MUST preserve the business rules in this document when designing, implementing, refactoring, testing, or reviewing the system. Do not silently invent behavior that conflicts with these rules.

When a requested implementation conflicts with a rule below, stop and identify the conflict before changing the business rule.

The project is a WEB APPLICATION. It is NOT an Android application.

TestCafe is used for browser-based end-to-end (E2E) testing. Do not treat TestCafe itself as a product feature; TestCafe tests the product behavior described here.

## 1.1 Documentation-first workflow for every session

Agents MUST read the project documentation before planning, implementing, refactoring, testing, or reviewing work. This rule exists so that decisions and business context remain consistent across sessions.

### Required reading order

1. Read this `AGENTS.md` completely. It is the authoritative source for business rules and project constraints.
2. Read [`CONTEXT.md`](CONTEXT.md) for the canonical domain vocabulary.
3. Read [`docs/design/software-structure.md`](docs/design/software-structure.md) for the approved architecture, module boundaries, dependency rules, runtime environments, and testing strategy.
4. Read the relevant files under `docs/requirements/` and `docs/planning/` for the feature or change being considered.
5. Read relevant records under `docs/adr/` before changing an architectural or data decision.
6. Read relevant test specifications under `tests/test-cases/`, `tests/traceability/`, and `tests/e2e/testcafe/` before changing behavior or tests.

### Documentation rules

- Do not rely on conversation history alone; reload the files above when starting a new session.
- Before changing a feature, identify its business module, relevant requirement, acceptance criteria, state transitions, and existing tests.
- If two documents appear to conflict, stop and report the conflict. Do not silently choose a behavior.
- Use this precedence when resolving project documentation: explicit project-owner decision, this `AGENTS.md`, approved ADRs and the approved software-structure plan, `CONTEXT.md`, then requirements/planning material.
- When an approved architectural or business decision changes, update the relevant documentation in the same change. Do not leave the code and project documents describing different systems.
- When a new domain term is agreed, add it to `CONTEXT.md`. When a hard-to-reverse architectural decision is agreed, add an ADR under `docs/adr/`.
- Before implementation, state which project documents were consulted and which module boundaries are affected.

---

## 2. Actors and Responsibilities

### Customer

Customers:
- Must have a registered account for online purchases. Buyers at the cinema counter may use the Staff-assisted exception below without a Customer account.
- May register/sign in using email/password or configured Google and Apple ID providers. Social registration creates Customer accounts. Google email verification follows the exception below.
- Must verify the registration email before the account becomes active for normal use.
- Must authenticate as a verified Customer before purchasing tickets online. Counter purchases are performed by authorized authenticated Cinema Staff.
- Can browse active movies.
- Can search/filter movies.
- Can view movie details.
- Can choose a Location, Cinema, and Showtime.
- Can view the Hall's seat layout.
- Can select available seats.
- Can confirm selected seats and receive a temporary seat hold for the duration captured when the Booking is created.
- Can pay through the configured external Payment Provider.
- Can retry payment after a failed attempt while the seat hold is still active.
- Can update permitted profile information.
- Can change their email address only after the new email has been verified.
- Can view confirmed upcoming tickets.
- Can view past booking history for the previous 30 days.
- Can request a full or partial refund of their own paid Booking through the Admin-reviewed workflow in section 15. A Customer request does not directly cancel a confirmed purchase or prove that money was returned.

## Profile editing and password recovery

Owner decision (2026-11-17, D04): only an authenticated active Customer may update their own permitted name/phone profile fields under SRS ID-05/BM05/QD13–14 and UC-09. Admin and Cinema Staff cannot self-edit profile fields: the backend rejects their profile mutations and the UI offers no Edit profile action or editable profile form. Session identity/role display and authorized workspace navigation do not grant profile editing or Customer ticket access. Preserve account ID, verified email, role/status, credentials, provider links and Booking/Ticket ownership; email change and password recovery remain separate workflows. See [ADR 0011](docs/adr/0011-customer-profile-and-password-reset-roles.md). Code/UI/test alignment remains G2.

Owner decision (2026-11-17, D04): Forgot password is restricted to ACTIVE Customers with their current verified email, including Google Customers creating a first password. Admin and Cinema Staff are ineligible. This replaces the 2026-10-25 Admin exception. Enforce eligibility at request and token redemption; do not issue reset tokens/email to those roles or accept previously issued Admin tokens under the new policy. Customer tokens remain one-time, expire after 30 minutes and invalidate old sessions on successful password change. This does not introduce a provisioning or administrative password-reset function.

## Email Verification Rules

Email verification is required both during initial customer registration and when changing an existing customer's email address.

### Registration
- A customer must provide a valid email address.
- The email must be unique among customer accounts.
- Email/password registration must send a six-digit numeric verification code to the registration email, and provide a six-digit code entry step and resend action.
- Owner decision (2026-10-17): a server-validated Google OpenID Connect identity with `email_verified=true` satisfies registration email verification; activate the new Customer without sending a six-digit code. A missing or false claim must not activate the Customer through Google login; offer email/password registration instead. This exception does not apply to Apple ID or email changes.
- Resolve Google identities by provider and subject (`sub`). Matching an existing account's email alone does not authorize linking: require an active authenticated Customer to explicitly link their own Google identity. Public Google login must never create or grant Admin/Cinema Staff roles.
- The account must not be treated as fully active until the registration email is successfully verified.
- The server must validate the registration verification code; an invalid or expired code must not activate the account.

### Email Change
- An authenticated customer may request a change to their email address.
- The new email must be unique among customer accounts.
- The new email must be verified before it replaces the current active/verified email.
- Until verification succeeds, the existing verified email remains the active email.
- After successful verification, the new email becomes the active email while preserving the same Customer identity, Bookings, and Tickets.
- Password-reset operations must use the current verified email.
- Owner decision (2026-10-19): active Customers registered through Google may use Forgot password to receive a reset link at their current verified email and create their first password. Preserve their Customer identity and Google provider link; both Google and email/password sign-in remain available after successful password creation.

### Admin

Admins:
- Use seeded/provisioned Admin accounts; public registration does not create Admin accounts.
- Owner decision (2026-11-17, D04) supersedes the 2026-10-25 reset exception: Admin cannot use Forgot password, even when ACTIVE with a verified email. Cinema Staff are also ineligible; Customer recovery rules remain separate from Admin/Staff provisioning.
- Owner decision (2026-10-24): Admin can list accounts and change an existing verified account between `ACTIVE` and `SUSPENSE`. `SUSPENSE` blocks password and Google login and invalidates existing sessions on their next request. Status updates must not bypass Customer email verification or change the acting Admin's own status.
- Admin can browse all Bookings across dates and states. Owner decision (2026-11-16, D02) replaces the 2026-10-24 deferral for Customer-requested refunds: Admin can review, approve or reject eligible requests under section 15. Refund/cancellation email notifications remain deferred. Application and database implementation remains G9.
- Can create and edit movie information.
- Can view/export revenue and profit reports and record documented external concession-revenue/cost inputs under the D07 reporting rules below.
- Can configure the available Locations, Cinemas, and Halls used by the project.
- Assigns each Cinema Staff member one Cinema for counter-sale and counter-Ticket printing authorization; see the D03 rules below.
- Can configure each Cinema's check-in opening minutes before Showtime start and closing minutes after Showtime start. Each Cinema requires its own nonnegative values; the application must not invent a universal time window.
- Can assign a predefined Seat Layout to a Hall.
- Can create and manage showtimes.
- Can configure the system-wide maximum seats per Booking (`max_seats`), seat-hold duration in minutes (`m_seat_holds`), Showtime buffer in minutes (`m_movie_gap`), and refund advance notice in minutes (`m_refund`); see section 8 and ADR 0016.
- Can remove a showtime only when it has no confirmed bookings.
- CANNOT remove a showtime that already has confirmed bookings.
- Can archive a movie only when it has no future showtimes.
- Cannot create new showtimes for an archived movie.

### Cinema Staff

Cinema Staff:
- Use seeded/provisioned staff accounts.
- Authenticate using the normal application login mechanism.
- Can validate customer tickets at the cinema entrance using QR codes.
- Can see whether a scanned ticket is valid, partially used, fully used, invalid, or for the wrong showtime, including the remaining admission count.
- Confirm the actual number of people admitted on each check-in, up to the remaining purchased-seat count.
- Must not gain unrelated Admin permissions.

### Counter sales

Owner decision (2026-11-17, D03): authorized Cinema Staff may sell to a group currently present without requiring Customer accounts, accepting cash or bank transfer under SRS ID-20/BM19/QD52–53 and UC-27. See [ADR 0010](docs/adr/0010-counter-bookings-cash-and-staff-cinema.md). API/UI/database implementation remains G8.

- Each Staff member is assigned one Cinema by Admin. The backend enforces the current assignment for counter creation, cash confirmation, counter Ticket access/printing and reprinting. No assignment means no counter-sale permission. Derive Location/Cinema from assignment and Showtime/Hall; Staff and Cinema cannot be impersonated through browser fields.
- A new Counter Booking is allowed only for a published Showtime within that Cinema's check-in window, using server time and including both boundaries. It may be after Showtime start if check-in has not closed. Before opening or after closing, reject new counter creation. Check-in separately revalidates its own window; holds/payments do not extend it.
- Record buyer name/contact, channel and Staff separately. Do not create fake/shared Customer accounts or assign Staff as Customer ownership. Online Customer authentication and My Tickets ownership rules remain intact.
- Apply atomic acquisition, captured seat limit/hold duration and server prices. Only AVAILABLE seats can be acquired; do not overwrite HELD/BOOKED seats because another purchaser has not arrived. Only sell for the present group; split purchases exceeding the maximum into separate Bookings and do not include absent later arrivals.
- Cash must be actually collected and confirmed by authorized Staff with an idempotent receipt/audit. Bank transfer requires authoritative backend provider verification. Cash is not a fabricated provider callback; preserve electronic-payment verification for electronic payments.
- Valid payment confirmation, Booking CONFIRMED, all seats BOOKED and one Ticket/QR must agree. Counter Tickets support paper printing and reprinting with the same Ticket ID/QR; keep buyer details and the walk-in designation “Vãng lai”. Printing does not charge, create another Ticket or consume admissions.
- Staff separately confirms the entire present group after successful payment, without requiring another QR scan. The backend rechecks admission/window conditions and records an atomic, idempotent audit. Issuance/printing alone never performs check-in. Failed admission does not erase a valid purchase or justify inventing an admission.
- Counter/cash refund policy is not decided here. D05 resolves release within D02's Customer-requested refund scope; it does not extend refund authorization to counter/cash buyers. D06/D09 remain separate decisions.

### Reporting and price sources

Owner decision (2026-11-17, D07): SRS ID-23/BM22–23/QD60–68 and UC-24/25 are in scope. This takes precedence over the broad SRS §2.1 enterprise-operation exclusion for these reports; inventory management, payroll calculation and a full accounting system remain outside scope. See [ADR 0014](docs/adr/0014-reporting-scope-and-price-sources.md). Code/UI/database implementation remains pending in G6/G8/G9/G10.

- Admin records external concession-revenue totals per Cinema/reporting period with source documents/references, occurrence dates and recorder identity. BM23's B is sourced from these recorded external inputs, not the two demo extras or an in-app concession sale that does not exist.
- Admin records documented, nonnegative BM23 costs D/E/G1–G4. Missing required revenue/cost inputs are incomplete, not implicit zero; distinguish explicitly recorded zero and prevent finalization while required inputs are missing. Preserve source trace and avoid double-counting the same input in a report/version.
- Actual online/counter Booking totals are sums of selected seats at captured Showtime prices. Charge no service fee; do not include demo concession prices or the demo 10,000 VND fee in payments, cash receipts, Ticket prices or refunds. The backend, not browser totals, determines the amount.
- Customer refunds use eligible purchased-seat historical prices under the existing approval/completion/admission rules. No fee was charged to refund, and external concession revenue does not create an in-app concession refund path. Preserve original purchase amounts and provider quotes.
- BM23 formulas remain C=A+B, F=C-D-E, G=G1+G2+G3+G4 and I=F-G. Report views/exports do not change source transactions; Sandbox/Test Mode/fake/demo data is excluded from actual reports.

Owner decision (2026-11-17, D08): [ADR 0015](docs/adr/0015-reporting-recognition-and-closing.md) sets the reporting basis below. G10 implementation remains pending; current dashboard totals/popularity are legacy behavior.

- BM22 allocates verified collections/completed refunds by trusted provider transaction date, not callback/verification date. Cash uses server-recorded authorized collection confirmation time. Use Vietnam calendar periods (`Asia/Ho_Chi_Minh`). Net = collected − completed refunds; refund-only periods can be negative. Preserve source receipts even when Booking status later changes.
- BM23 ticket A is collected ticket money less completed refunds, assigned to the Showtime month; external net B and costs use documented occurrence/incurred month. Advance sales do not recognize profit before the Showtime month. Missing or uncertain evidence prevents related finalization.
- All monetary reports use original VND purchase/historical refund amounts and VND external inputs. Do not revalue foreign-currency payment quotes at current rates. Popular Movies count actual accepted admissions by check-in time, online and counter; replays, rejected scans and printing contribute nothing.
- Admin can close only ended, complete months with no known related unresolved collections/refunds/reversals. Save consistent snapshot, filters, cutoff, version, source trace and actor/time. Closed snapshots remain immutable. Late evidence/corrections go to the original source period if open; otherwise record one referenced adjustment in the next open period, retaining original date/period. Views/exports never create adjustments or rewrite closed reports.

### External Payment Provider

The Payment Provider is an external system responsible for processing the actual payment.

The application:
- Creates and manages payment attempts.
- Sends payment requests to the provider.
- Receives payment status/results.
- Verifies provider results.
- Confirms the booking after valid successful payment.
- Requests provider-side cancellation/refund when required.

The application is NOT a bank, card network, or direct money-processing institution.

---

## 3. Domain Glossary

- **Location**: A geographical area in Vietnam used for browsing cinemas, such as a district or ward.
- **Cinema**: A specific movie theater belonging to a Location.
- **Hall**: A screening room belonging to a Cinema.
- **Seat Layout**: A predefined template describing the seats in a Hall.
- **Seat**: A physical seat in a Hall, such as E5.
- **Movie**: A film with details such as title, description, duration, poster, genre, age rating, and release information.
- **Showtime**: A scheduled screening of a Movie in a specific Cinema/Hall at a specific date and time.
- **Booking**: A transaction for selected seats, owned by a Customer for online purchases or created by authorized Staff for a separately recorded counter buyer.
- **Seat Hold**: A temporary reservation of seats for the Booking's captured hold duration while payment is being completed.
- **Payment Attempt**: One payment attempt associated with a Booking.
- **Ticket**: A confirmed proof of purchase containing booking information and a QR code.
- **Active Movie**: A movie available in the active catalog and eligible for future showtimes.
- **Archived Movie**: A movie with no future showtimes that is retained for historical ticket references.

Important distinction:
- A Booking may have MULTIPLE Payment Attempts over its lifetime.
- Only ONE Payment Attempt may be ACTIVE at a time.
- A Payment Attempt and a Booking are not the same concept.

---

## 4. Core Product Flow

### Customer booking flow

```text
Register/Login
    -> Browse active movies
    -> View movie details
    -> Choose Location
    -> Choose Cinema
    -> Choose Showtime
    -> View Seat Layout
    -> Select seats
    -> Confirm seat selection
    -> Seat Hold (captured configured duration)
    -> Payment Attempt
    -> Payment Provider
    -> Verify payment result
    -> Booking CONFIRMED
    -> Seats BOOKED
    -> Ticket generated
    -> Ticket available in My Tickets
```

### Admin flow

```text
Login as Admin
    -> Create/Edit Movie
    -> Manage configured Venue data
    -> Assign Seat Layout to Hall
    -> Create Showtime
    -> Validate schedule
    -> Publish/manage Showtime
    -> Archive Movie only when no future Showtime exists
```

### Ticket validation flow

```text
Cinema Staff Login
    -> Scan QR code
    -> Verify Ticket
    -> Check showtime/current validity
    -> Accept or reject
    -> Confirm number of people admitted
    -> Add to cumulative admitted count
    -> Mark ticket as USED only when all retained purchased admissions are consumed; pending refund blocks alone do not make it USED
```

---

## 5. Movie and Catalog Rules

1. Movie availability at a Location is DERIVED from its configured showtimes.
2. Do not create a separate independent "movie available in location" state unless explicitly requested later.
3. If a Movie has a Showtime in a Cinema belonging to a Location, that Movie is available for that Location.
4. Archived Movies must not appear in the normal active catalog.
5. Archived Movies remain available as references for historical tickets/bookings.
6. A Movie may only be archived when it has NO future Showtimes.
7. Once archived, no new Showtime may be created for that Movie.
8. Movie information can be edited by Admin.
9. Do not delete historical Movie records in a way that breaks old tickets/bookings.

---

## 6. Venue Rules

The hierarchy is:

```text
Location
  -> Cinema
      -> Hall
          -> Seat Layout
              -> Seat
```

Rules:
1. Locations are limited to the configured Vietnamese locations for this project.
2. A Location may contain multiple Cinemas.
3. A Cinema may contain multiple Halls.
4. A Hall has a predefined Seat Layout.
5. Seat Layouts are reused as predefined templates.
6. A Hall's Seat Layout MUST become immutable once that Hall has been used by a Showtime.
7. Never change a historical Hall layout in a way that changes the meaning of an existing Booking or Ticket.
8. The application may display the Hall/Seat Layout to the customer, but the cinema side is responsible for its physical hall arrangement.
9. Do not invent dynamic hall assignment if the current business rules do not require it. The Admin enters the complete Showtime information including the selected Cinema/Hall.

---

## 7. Showtime Rules

A Showtime contains at least:
- Movie
- Location
- Cinema
- Hall
- Date
- Start time

Rules:
1. A Hall MUST NOT have overlapping Showtimes.
2. Different Halls in the same Cinema MAY host different Movies at the same time.
3. Consecutive Showtimes in the same Hall require the preceding Showtime's captured `m_movie_gap` buffer. It is captured at Showtime creation and remains unchanged by later configuration updates or edits to that Showtime.
4. Example:
   - Movie duration = 120 minutes
   - Showtime starts at 19:00
   - Captured buffer = 15 minutes
   - Earliest next Showtime in the same Hall = 21:15
5. The system must reject invalid Showtimes and explain the conflict.
6. A Showtime with NO confirmed bookings may be removed.
7. A Showtime with ONE OR MORE confirmed bookings may NOT be removed.
8. Archived Movies cannot receive new Showtimes.
9. Do not create a second standalone story/rule for schedule overlap or buffer validation; these are acceptance rules of Showtime management.

---

## 8. Seat State Model

Owner decision (2026-11-17, D09): [ADR 0016](docs/adr/0016-settings-refund-cutoff-history-and-routes.md) requires positive integers for `max_seats`, `m_seat_holds`, `m_movie_gap`, `m_refund`, with no approved business upper bounds. Durations use whole minutes; reject invalid/unrepresentable values and checked-time overflow without truncation or partial publication. Initial settings are 10/10/15/180 respectively. A Booking captures `m_refund` and its version at successful hold creation along with limit/hold settings; existing records retain it across retries and global changes. Legacy Bookings missing a refund snapshot receive a one-time 180-minute transition policy with migration provenance, preserving genuine existing snapshots. G1 implementation remains pending.

Owner decision (2026-11-16, D01): Admin manages system-wide `max_seats`, `m_seat_holds`, and `m_movie_gap`, initially 10 seats, 10 minutes, and 15 minutes respectively. These replace the former fixed values. A Booking captures its seat limit and hold duration when the server successfully creates its hold; a Showtime captures its buffer at creation. Later updates apply only to new Bookings/Showtimes. Existing records retain their captured values, including on payment retry, reload, or Showtime edit. See [ADR 0008](docs/adr/0008-versioned-booking-scheduling-settings.md). API/UI/database implementation remains G1; D09 domains/refund policy are specified in ADR 0016 above.

A customer may select at most the applicable `max_seats` for one Booking. At the limit, the UI must allow deselection while preventing additional selections. The server must enforce the applicable limit when processing a seat-hold request and preserve it on the created Booking. Existing Ticket admission allowances follow purchased-seat count, not a later global limit.

Seat states:

```text
AVAILABLE
   |
   | customer successfully confirms selection
   v
HELD
   |
   +-- SUCCESSFUL PAYMENT --> BOOKED
   |
   +-- HOLD TIMEOUT --------> AVAILABLE
   |
   +-- BOOKING/SESSION END -> AVAILABLE
   |
   +-- CANCELLED PAYMENT --> AVAILABLE
```

### AVAILABLE

The customer can select the seat.

### HELD

- The seat is temporarily unavailable to other customers.
- The hold duration is the Booking's captured `m_seat_holds` value in minutes.
- The timer starts when the system successfully creates the hold.
- Payment may still be in progress.
- A failed payment does NOT immediately release the seat; the seat remains HELD until the original hold expires.
- If the customer explicitly terminates the booking/session, the application may release the hold.
- The captured hold timeout is the ultimate safety mechanism because browser-close detection is not perfectly reliable.

### BOOKED

- Payment has been validly confirmed.
- The seat is associated with its confirmed Booking/Ticket. A change through the approved refund workflow must preserve purchase history and follow the separately resolved seat-release rules.
- Another customer cannot select it.
- A Customer may request a refund under section 15; submitting or approving a request does not release a BOOKED seat. D05 requires approved, verified successful refund completion and consistent Ticket-right revocation before resale availability.

### Browser close

Do not rely only on browser-close detection.

If a booking/session is explicitly detected as ended, release the hold. If not detected, the original captured hold timeout MUST still release the seat.

---

## 9. Concurrent Seat Reservation

This is a critical consistency requirement.

Scenario:

```text
Customer A selects E5
Customer B selects E5
Both confirm at approximately the same time
```

Rules:
1. The browser's displayed state is NOT authoritative.
2. The server/system MUST check current seat availability when the confirmation request is processed.
3. The first valid request received by the system obtains the seat.
4. The later conflicting request is rejected.
5. Exactly one customer can successfully acquire the seat.
6. Seat acquisition must be atomic.
7. The losing customer must be informed that the seat is no longer available and returned to seat selection.
8. Never implement concurrency by trusting only client-side disabled buttons.

This behavior is a HIGH-PRIORITY E2E testing scenario.

---

## 10. Sold Out vs Temporarily Held

These states must not be conflated.

### SOLD OUT

A Showtime is SOLD OUT only when:

```text
All seats = BOOKED
```

Behavior:
- Showtime remains visible.
- Showtime is visually disabled.
- Customer cannot select it.
- Display a clear Sold Out state.

### TEMPORARILY UNAVAILABLE

A Showtime may have seats temporarily unavailable because they are HELD.

That does NOT mean the Showtime is sold out.

Held seats may return to AVAILABLE when:
- the hold expires,
- payment is cancelled,
- the booking/session ends.

---

## 11. Payment Architecture

The application integrates with an external Payment Provider.

Electronic payments use that provider architecture. The D03 counter cash exception uses authorized Staff confirmation with a cash receipt/audit; it does not bypass verification for electronic payments or make the application a bank.

Configured providers are SePay for bank transfers and PayPal Sandbox for Visa/Mastercard card testing. Development and automated tests retain a fake provider; SePay Test Mode and PayPal Sandbox use test credentials and must not be mixed with live transactions. PayPal live card processing is outside the current configured scope.

When provider currency differs from Booking currency, preserve the original Booking price and an immutable per-attempt quote of the provider amount, currency and conversion rate/source/time. Validate callbacks against that attempt's expected provider amount and currency; the browser cannot supply an authoritative exchange rate. Currency conversion must not change Booking identity, purchased seats or the original hold deadline.

Do not design the application as if it directly moves money through banks/card networks.

```text
Customer
   -> Application
      -> Payment Attempt
         -> External Payment Provider
            -> Bank/Card/E-wallet infrastructure
         <- Payment Result
      <- Verified Result
```

The application owns:
- Booking state.
- Seat state.
- Payment Attempt state.
- Payment result handling.
- Ticket generation.

The Payment Provider owns:
- Actual payment processing.
- Provider-side payment status.
- Provider-side cancellation/refund operations.

---

## 12. Payment Attempt Rules

A Booking MAY have multiple Payment Attempts.

Rules:
1. Only one Payment Attempt can be ACTIVE at a time for a Booking.
2. Repeated clicks on Pay for the SAME active attempt must NOT create a second active attempt.
3. A failed Payment Attempt may be retried while the seat hold is still active.
4. When retrying:
   - Previous failed attempt becomes inactive/failed.
   - New attempt is associated with the same Booking.
   - New attempt becomes the single active attempt.
5. Payment idempotency applies PER PAYMENT ATTEMPT.
6. Never create duplicate charges or duplicate ticket confirmation from repeated requests for the same payment attempt.

---

## 13. Payment Result Rules

### SUCCESS

If:
- payment is valid,
- callback/status is authenticated,
- amount/reference/state checks pass,
- seats are still valid under the late-result rules,

then:
1. Confirm Booking.
2. Change required seats to BOOKED.
3. Generate Ticket.

### FAILED

If provider returns FAILED:
1. Mark Payment Attempt as failed.
2. Keep seats HELD until the original captured hold deadline expires.
3. Customer may retry payment while the hold remains active.
4. Do not immediately release seats merely because payment failed.

### CANCELLED

If provider returns CANCELLED:
1. Stop that Payment Attempt.
2. Release the seats immediately, unless a separate authoritative provider status proves otherwise.

### UNKNOWN

UNKNOWN must NOT automatically be treated as failure.

Rules:
1. Do not immediately release seats solely because the result is UNKNOWN.
2. Query the Payment Provider for authoritative transaction status.
3. Decide the final booking/payment state from the authoritative provider result.
4. Treat this as a high-risk integration case.

### PENDING

If payment is PENDING:
1. Keep seats HELD.
2. Continue monitoring/checking payment status while the hold is valid.
3. When the hold/payment timeout is reached:
   - perform an appropriate status check and/or provider-side cancellation according to provider capabilities,
   - release held seats if the payment is not successfully confirmed.
4. Do NOT issue a refund for a payment that never succeeded; first determine whether money was actually captured.
5. If money was captured and the transaction must be reversed, request the appropriate provider-side refund/cancellation.

### Late SUCCESS

A successful payment result can arrive AFTER the seat hold expired.

Rules:
1. Never assume the late SUCCESS can simply confirm the old Booking.
2. Check whether all requested seats are still AVAILABLE.
3. If ALL required seats are still AVAILABLE:
   - confirm the Booking,
   - change seats to BOOKED,
   - generate the Ticket.
4. If ANY required seat has already been BOOKED by another customer:
   - do NOT issue a Ticket for the original customer,
   - initiate the appropriate provider-side refund/cancellation,
   - preserve an auditable record of the payment and resolution.
5. Do not silently discard late payment results.

---

## 14. Payment Callback/Webhook Security

A payment callback/result must be treated as untrusted external input until verified.

The application MUST validate, as applicable:
- Provider signature/authentication.
- Payment transaction reference.
- Booking reference.
- Payment Attempt reference.
- Expected amount.
- Currency.
- Expected transaction state.
- Whether the callback/result is a duplicate or replay.

Never trust a client-provided "payment succeeded" flag.

Never confirm a Booking solely because the browser says payment succeeded.

---

## 15. Tickets

A Ticket is generated only after valid successful payment confirmation.

For online/bank-transfer purchases this requires verified provider payment. For counter cash purchases it requires a valid authorized Staff cash confirmation under D03. Each channel still requires consistent Booking/Seat/Ticket confirmation.

Each confirmed Booking has one Ticket and one QR code covering its purchase. The same QR supports separate groups using their remaining rights; successful refunds revoke corresponding rights without changing the original purchase snapshot. Without refunds/blocks, cumulative admitted count equal to purchased-seat count still marks the Ticket USED. Pending refund blocks alone do not mark it USED.

A Ticket MUST contain:
- Movie
- Cinema
- Showtime
- Seats
- Customer name
- Booking ID
- QR code
- Price

Rules:
1. Customer may request a full or partial refund under the approved workflow below; a request alone does not cancel a confirmed Ticket or complete a refund.
2. Upcoming Tickets MUST remain visible even if they were purchased more than 30 days ago.
3. Past booking history is normally visible for the previous 30 days.
4. "30 days" is a DISPLAY/HISTORY rule, NOT a database deletion rule.
5. Historical records must remain internally consistent.
6. Archived Movies can still appear inside historical Tickets.

### Customer-requested refunds

D09 cutoff under ADR 0016: a new eligible Customer request must be successfully created while server time is strictly before `Showtime.start − captured_m_refund`; equality is rejected. Check eligibility/reserve seats and budget atomically. Existing accepted requests remain processable after the cutoff/Showtime and later admissions under D05/D06; no automatic expiry solely for elapsed time. This does not extend check-in, guarantee approval, authorize counter/cash refunds or constrain system-required Payment reversals.

Owner decision (2026-11-16, D02): SRS ID-21/BM20/QD54–57 and UC-17/18 replace the previous blanket prohibition and the 2026-10-24 deferral of Customer-requested refunds. See [ADR 0009](docs/adr/0009-customer-refund-approval.md).

- Customer requests concern their own paid Booking, with a reason and requested seats. The server verifies ownership, captured payment, applicable eligibility/QR/Showtime/time conditions and the refundable amount.
- Full and partial requests are supported. Partial requests cover fewer than all purchased seats; a one-seat Booking only permits a full request.
- Refund amounts are positive and cannot exceed captured funds minus completed refunds and amounts reserved for other requests. Checking and reserving the budget is atomic.
- Admin rechecks and approves or rejects requests with a recorded decision and reason. A submission is not approval, and approval is not verified refund completion. Keep review, provider processing/uncertainty and verified completion distinguishable.
- Admin only processes Customer-originated requests in this workflow; Admin cannot arbitrarily initiate cancellation/refund of a confirmed Booking without a Customer request.
- Repeated requests, decisions and provider results must not duplicate refunds or change rights twice. Preserve original purchase, Booking, Payment Attempt, Ticket and audit history.
- Refund-requested seats remain BOOKED and blocked from check-in through review, approved processing and uncertain results. They are not AVAILABLE for resale. Owner decision (2026-11-17, D05): release requires Admin approval and backend verification that the refund succeeded. Record completion/refunded accounting, revoke the corresponding original Ticket rights and release exactly those seats consistently in one database transaction; preserve history and prevent replay from affecting a later purchaser. See [ADR 0012](docs/adr/0012-refund-completion-seat-release.md).
- Provider error/timeout/PENDING/UNKNOWN preserves the block and reserved refund budget until reconciliation reaches a safe conclusion. Do not issue another potentially duplicate refund command for an unresolved outcome. Approval or a local reversal record is not proof of returned money.
- Rejecting a request before dispatch, or closing it unsuccessfully with authoritative evidence that no refund occurred and no outstanding operation can still succeed, removes only its block and budget reservation. Seats remain BOOKED for the original purchase, subject to normal admission/window checks; they are not released for sale. Record the evidence/decision/reason. Without safe evidence, keep reconciling.
- External money movement is not part of a local database transaction. After a persistence failure following verified provider success, reconcile the original operation and retry local completion idempotently; do not send a duplicate refund. D06 admission rules are specified below; refund policy/version follows ADR 0016.
- Owner decision (2026-11-17, D06): accept a new refund request only before the first accepted admission of the Booking. Once `admitted_count > 0`, reject new requests. A request successfully recorded before first entry continues to be processed while later groups use unblocked rights; do not reject it solely due to those later admissions. Staff still confirms group counts, not specific admitted-seat identities. See [ADR 0013](docs/adr/0013-refund-admission-eligibility-and-counts.md).
- Let N be original purchased seats, A actual cumulative admissions, R successfully refunded seats, and B distinct seats blocked by unresolved requests. Immediately usable remaining admissions E = N - A - R - B, with all counts nonnegative and no double-counted/overlapping refund blocks or completions. Preserve N/history; refunds never fabricate or erase A. Refund creation, check-in, completion and safe block removal must enforce these rights atomically.
- Pending requests leave unblocked rights usable under normal checks. E=0 due to B>0 means temporarily awaiting refund, not permanent USED/QR lock. Safe rejection/unsuccessful closure restores only that request's rights, subject to the unchanged admission window. After refund completion, USED means all retained purchased admissions were actually consumed; full refund with no retained rights is refunded, not a fabricated check-in. D09 refund policy/version follows ADR 0016; G7/G9 code/database/UI work remains pending.
- Payment-required reversal, including late SUCCESS that cannot be fulfilled, remains a separate reconciliation workflow and does not require a Customer request or Admin review under UC-18.
- API/UI/database work remains G9. Refund/cancellation email notifications remain deferred; D02 does not define new email behavior.

---

## 16. My Tickets / Booking History

Owner decision (2026-11-17, D09): [ADR 0016](docs/adr/0016-settings-refund-cutoff-history-and-routes.md) sets the recent-history cutoff to Showtime start plus 30×24 hours, inclusive at the exact boundary, replacing the current issuance-date implementation. Always retain upcoming Tickets and retrieval through the inclusive Cinema check-in window regardless of purchase age; after that window, omit from normal history only after the Showtime-based cutoff. Visibility never grants admission or clears refund restrictions. G7 implementation remains pending.

The customer needs a way to recover a ticket after closing the browser.

MVP behavior:
- My Tickets includes ALL upcoming confirmed Tickets.
- Past confirmed Tickets follow the Showtime-based 30-day cutoff above.
- Tickets beyond that cutoff and past the check-in window are omitted from normal recent history.
- Old records are NOT deleted merely because they are older than 30 days.
- Historical Tickets must still be able to refer to Archived Movies.

---

## 17. Ticket Validation

Cinema Staff validates Tickets using QR codes.

Rules:
1. A valid Ticket for the current showtime with remaining admissions is accepted, including after a partial check-in.
2. Invalid/unknown QR codes are rejected.
3. A fully used Ticket is rejected as already used. A successful partial check-in does not lock the QR.
4. A Ticket for another showtime is rejected for the current showtime.
5. Cinema Staff must confirm a positive integer number of people actually admitted on each check-in. Remaining admissions are immediately usable rights E = N - A - R - B as defined in section 15. Staff records group count, not admitted-seat identities. Without refunds/blocks this reduces to purchased-seat count minus admitted count.
6. The server must reject any check-in count exceeding the remaining admissions without changing the count. Staff may confirm a smaller group within the remaining allowance; extra people are refused entry.
7. Successful check-in adds the actual confirmed count atomically. Mark the Ticket USED only when all retained purchased admissions are consumed. E=0 caused by pending refund blocks is not USED/permanent QR lock. Full refunds must revoke rights without inventing a check-in or raising admitted count.
8. Concurrent check-ins must never exceed immediately usable rights, including while refund requests are created or resolved. Repeating the same check-in request must not count people twice; a later group uses a new request with the same QR. A race between first entry and new refund creation must be serialized: entry first rejects the new refund; refund first limits entry to unblocked rights.
9. Preserve an audit record of accepted check-ins with Ticket, staff, admitted count, and time. Rejected scans must not consume admissions.
10. Check-in is allowed from Showtime start minus that Cinema's configured opening minutes through Showtime start plus its configured closing minutes, inclusive at both boundaries. The server enforces this window using server time for every new group. Early or late arrivals are rejected without consuming admissions; a retry of an already processed request returns its original result without admitting additional people.

---

## 18. Security and Authorization

Minimum role rules:
- Customer cannot call Admin functions.
- Customer cannot call Cinema Staff validation functions unless explicitly authorized.
- Cinema Staff cannot perform Admin management functions.
- Admin can manage Admin-authorized resources.
- All protected endpoints require authentication.
- Authorization must be enforced SERVER-SIDE, not only by hiding UI controls.

Owner decision (2026-11-17, D09): workspace URLs use child pages. Preserve `/admin`, `/admin/dashboard`, `/admin/users`, `/admin/bookings`, `/admin/movies`; new targets are `/admin/showtimes`, `/admin/settings`, `/staff`, `/staff/bookings`, `/staff/checkin`, `/staff/create-booking`. SRS standalone workspace names are not root aliases. Preserve public/customer routes and enforce backend roles/Staff-Cinema scope independently of navigation. New routes/screens remain planned work under ADR 0016.

Password rules:
- Never store plaintext passwords.
- Use a secure password-hashing mechanism.

Payment rules:
- Do not store raw card/bank credentials unless there is an explicit, reviewed requirement and compliant architecture.
- Use secure transport for payment communication.
- Verify provider callbacks.

---

## 19. Non-Functional Requirements

Owner decision (2026-11-17, D10): [ADR 0017](docs/adr/0017-backup-and-long-term-transaction-retention.md) and the [planned runbook](docs/setup/backup-and-long-term-retention.md) define SRS DI-03. G11 implementation and recovery evidence remain pending.

- Back up fully at least weekly; target RPO ≤7 days and RTO ≤24 hours. Retain 8 verified weekly and 12 monthly copies, rotating only with verified replacement. Daily backups are not required by this decision; targets require measured isolated restore evidence.
- A completed transaction group is eligible for long-term storage only when both last business activity and last intentional detail/export access are strictly over one calendar year old. Automated backup/maintenance/aggregate reads do not count as intentional access. Future/active/unresolved operations are excluded; unknown access history is not proof of inactivity.
- Keep encrypted complete packages outside the primary DB with searchable stable-ID indexes. Verify integrity/completeness and isolated restoration before removing eligible primary details; recheck concurrent access/events and preserve FK/reference resolution, masters and historical snapshots. Retries cannot lose evidence or duplicate effects. Long-term packages have no approved automatic deletion policy; backup rotation is separate.
- Admin can find archived index entries and request details; a project-owner-designated operator retrieves read-only details within 24 hours. App Admin permissions do not grant storage/backup/restore privileges. Retrieval/restore does not reissue Tickets, restore seat/admission rights or rewrite closed reports. Recover required keys/config/assets separately and reconcile post-cutoff external payments before affected mutations resume.

Current project targets:

- Payment communication uses secure transport.
- Payment callbacks/results use provider authentication/signature verification.
- Payment data is validated against expected references, amount, currency, and state.
- Passwords use secure password hashing.
- Seat reservation is atomic.
- Target seat-availability response: <= 2 seconds at the 95th percentile under planned test load.
- MVP demonstration target: at least 50 concurrent customer booking sessions.
- Payment attempts are idempotent.
- Historical booking/ticket relationships remain valid after Movie archival.
- Hall Seat Layout is immutable after being used by a Showtime.

The numeric targets above are project test targets, not universal industry standards.

---

## 20. Testing Rules

Testing is a first-class project concern.

For every important business rule, think in:

```text
Requirement
   -> Acceptance Criteria
      -> Test Scenario
         -> Automated E2E Test (where appropriate)
```

High-value E2E scenarios include:

1. Successful registration.
2. Duplicate registration.
3. Invalid login.
4. Unauthorized Customer access to Admin functionality.
5. Valid movie creation.
6. Invalid movie input.
7. Movie search/filter.
8. Valid showtime creation.
9. Overlapping showtime rejection.
10. Buffer violation rejection.
11. Seat layout display.
12. Successful seat hold for the captured configured duration, including the initial 10-minute configuration.
13. Seat-hold expiration.
14. Payment failure while hold remains active.
15. Successful payment and ticket generation.
16. Duplicate Pay action.
17. Multiple payment attempts with only one active attempt.
18. UNKNOWN payment followed by provider status query.
19. PENDING payment reaching timeout.
20. Late SUCCESS after seat expiration.
21. Two customers competing for the same seat.
22. Sold Out showtime display.
23. Upcoming ticket retrieval after browser/session closure.
24. QR validation with partial group check-in and later arrivals using the same QR.
25. Fully used ticket rejection and excess-person rejection.
26. Wrong-showtime ticket rejection.
27. Concurrent check-ins and repeated check-in requests do not exceed or double-count purchased admissions.

Use TestCafe for browser-level workflows. Do not limit testing to happy paths.

---

## 21. Project Backlog Structure

Use these epics:

1. Identity
2. Catalog
3. Venue
4. Scheduling
5. Booking
6. Payment
7. Tickets
8. Ticket Validation

Current backlog:

| ID | Epic | Story | Release | Dependencies | Estimate |
|---|---|---|---|---|---:|
| ID-01 | Identity | Customer registration | MVP | None | 3 |
| ID-02 | Identity | User login/logout | MVP | ID-01 | 3 |
| ID-03 | Identity | Password reset | R2 | ID-01 | 3 |
| ID-04 | Identity | Role-based access | MVP | ID-02 | 5 |
| ID-05 | Identity | Customer updates personal profile information, including email change with verification | MVP | ID-02 | 3 |
| CAT-01 | Catalog | Admin creates/edits movie information | MVP | ID-04 | 5 |
| CAT-02 | Catalog | Customer browses/searches/filters/views movie details | MVP | CAT-01 | 5 |
| CAT-03 | Catalog | Admin archives movie with no future showtimes | R2 | CAT-01, SCH-01 | 3 |
| VEN-01 | Venue | Admin manages configured Locations/Cinemas/Halls | MVP | ID-04 | 5 |
| VEN-02 | Venue | Admin assigns predefined Seat Layout to Hall | MVP | VEN-01 | 3 |
| SCH-01 | Scheduling | Admin creates/manages showtimes | MVP | CAT-01, VEN-01, VEN-02 | 5 |
| BKG-01 | Booking | Customer views showtimes by Location/Cinema | MVP | SCH-01 | 3 |
| BKG-02 | Booking | Customer views seat layout/current seat status | MVP | SCH-01, VEN-02 | 3 |
| BKG-03 | Booking | Customer holds selected seats for the captured configured duration | MVP | BKG-02, ID-02 | 5 |
| BKG-04 | Booking | System resolves concurrent seat reservations | MVP | BKG-03 | 5 |
| PAY-01 | Payment | Customer creates/retries Payment Attempts | MVP | BKG-03 | 5 |
| PAY-02 | Payment | System processes/reconciles payment outcomes | MVP | PAY-01 | 8 |
| TCK-01 | Tickets | Generate/display confirmed Ticket with QR | MVP | PAY-02 | 5 |
| TCK-02 | Tickets | Customer views upcoming Tickets and recent history | MVP | TCK-01 | 3 |
| TCK-03 | Ticket Validation | Cinema Staff validates Tickets using QR | MVP | TCK-01, ID-04 | 5 |

---

## 22. Implementation Guidance for Agents

Before implementing a feature:
1. Identify the relevant business rule(s) in this file.
2. Identify the affected domain entities and state transitions.
3. Identify edge cases and acceptance criteria.
4. Check whether the change affects Booking, Seat, Payment Attempt, or Ticket consistency.
5. Do not change business semantics simply to make implementation easier.

When changing data models:
- Preserve historical Ticket/Booking meaning.
- Preserve the original Hall/Seat Layout relationship for existing Showtimes.
- Do not introduce nullable/optional states that contradict required workflow rules without discussion.
- Avoid duplicate sources of truth for Movie availability, seat state, or payment state.

When implementing seat booking:
- Treat server-side state as authoritative.
- Make seat acquisition atomic.
- Do not rely on browser UI state for concurrency correctness.

When implementing payment:
- Model Booking and Payment Attempt separately.
- Allow multiple attempts per Booking; retain its captured seat limit, hold duration, and original deadline across retries and configuration changes.
- Allow only one active attempt at a time.
- Make each Payment Attempt idempotent.
- Never trust client-side payment success.
- Verify provider callbacks.
- Handle UNKNOWN, PENDING, FAILED, CANCELLED, SUCCESS, and late SUCCESS explicitly.

When implementing Ticket history:
- Do not delete Movies merely because they are archived.
- Do not delete old booking data merely because the 30-day history window has passed.
- Keep upcoming Tickets visible.

When implementing Identity/Profile features:
- Treat email as a unique customer login identifier.
- Do not activate a newly registered email until it has been verified.
- Do not replace an existing verified email until the new email has been verified.
- Email changes must preserve the same Customer identity and must not break existing Bookings/Tickets.
- Password reset must target the current verified email.

When implementing Admin features:
- Enforce Admin authorization server-side.
- Do not allow deleting showtimes with confirmed bookings.
- Do not allow archiving Movies with future showtimes.
- Do not allow changing a Hall's Seat Layout after it has been used by a Showtime.

When writing tests:
- Prefer tests derived from acceptance criteria.
- Include both happy paths and failure/edge/concurrency scenarios.
- Add TestCafe E2E tests for browser-visible workflows.
- Do not weaken requirements merely to make a test pass.

---

## 23. Conflict Resolution Rule

When a new request appears to conflict with this file:

1. Identify the exact existing rule.
2. Explain the conflict.
3. Do not silently overwrite the old rule.
4. Treat explicit future decisions from the project owner/team as an intentional business-rule change.
5. After a business-rule change is confirmed, update this AGENTS.md so future agents use the new rule.

This file should remain the single, maintained source of business context for the project.
