# Online Movie Ticket Booking Web Application
## Agent-Readable Project Requirements & Product Backlog

## 1. Project Overview

**Project name:** Online Movie Ticket Booking Web Application  
**Project type:** Web application  
**Testing focus:** End-to-end (E2E) and functional testing using TestCafe.

**Actors:** Customer, Admin, Cinema Staff, External Payment Provider.

**Customer flow:** Register/Login -> Browse Movies -> Movie Details -> Location -> Cinema -> Showtime -> Seat Layout -> Select Seats -> Hold for captured configured duration -> Payment -> Confirmed Booking -> Ticket with QR Code -> Ticket Validation.

## 2. Domain Glossary

| Term | Definition |
|---|---|
| Location | A geographical area in Vietnam used for browsing cinemas, such as a district or ward. |
| Cinema | A specific movie theater belonging to a Location. |
| Hall | A screening room belonging to a Cinema. |
| Seat Layout | A predefined template describing the physical seats in a Hall. |
| Seat | A physical seat in a Hall, e.g. E5. |
| Movie | A film shown in the system, with title, description, duration, poster, genre, age rating, etc. |
| Showtime | A scheduled screening of a Movie in a specific Cinema and Hall at a specific date/time. |
| Seat Hold | Temporary reservation of selected seats for the duration captured on the Booking while payment is completed. |
| Booking | An online Customer purchase or a Staff-created counter purchase for separately recorded buyer details and selected seats. |
| Payment Attempt | One attempt to pay for a Booking. A Booking may have multiple attempts, but only one active attempt at a time. |
| Ticket | Confirmed proof of purchase for one Booking, with one QR covering all purchased seats and supporting groups arriving separately. |
| Customer | Registered user who browses movies and purchases tickets. |
| Admin | User who manages movies, venues, halls, and showtimes. |
| Cinema Staff | Authorized staff member who validates tickets and may sell/print counter Tickets within their assigned Cinema. |
| Active Movie | Movie currently available for normal catalog/showtime management. |
| Archived Movie | Movie with no future showtimes; retained for historical ticket references. |

## 3. Core Business Rules

### Authentication and roles
- Online purchases require a registered, verified and authenticated Customer. Authorized Staff may sell to buyers without Customer accounts under the counter-sale exception below.
- Customer, Admin, and Cinema Staff are separate roles.
- Admin and Cinema Staff accounts are provisioned/seeded rather than publicly registered.
- Protected operations require authentication and role authorization.

### Movie and venue
- The project uses a fixed set of locations in Vietnam.
- A Location can contain multiple Cinemas.
- A Cinema can contain multiple Halls.
- Each Hall has a predefined Seat Layout.
- A Hall's Seat Layout is immutable once the Hall has been used by a Showtime.
- Admin enters complete movie and showtime information.
- Cinema does not need its own management account in the MVP.
- A movie's availability at a Location is derived from its showtimes.

### Showtimes
- A Hall cannot have overlapping showtimes.
- Different Halls in the same Cinema may host different movies at the same time.
- Consecutive showtimes in the same Hall require the preceding Showtime's captured `m_movie_gap` buffer.
- Example with a captured 15-minute buffer: movie duration 120 minutes, previous start 19:00 => next start >= 21:15.
- A showtime with no confirmed bookings can be removed.
- A showtime with confirmed bookings cannot be removed.
- A movie can only be archived when it has no future showtimes.
- Archived movies cannot receive new showtimes.

### Configurable Booking and Scheduling rules

Owner decision 2026-11-16 resolves SRS alignment D01: Admin manages system-wide `max_seats`, `m_seat_holds`, and `m_movie_gap`, initialized to 10 seats, 10 minutes, and 15 minutes. A Booking captures its limit and hold duration when the server successfully creates its hold; a Showtime captures its buffer at creation. Configuration changes apply only to new records. Payment retry, reload and editing an existing Showtime preserve captured values and the original hold deadline. Scheduling still validates edits using the retained buffer. See [ADR 0008](../adr/0008-versioned-booking-scheduling-settings.md).

This is the approved target; the current SQL and demo UI still use fixed values until G1 is implemented. D09 [ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md) records integer domains, captured refund policy and cutoff; Cinema check-in windows retain their separate per-Cinema rules. Initial-value examples below are test data, not permanent limits.

### Seat states
```text
AVAILABLE
    |
    | customer confirms seat selection
    v
HELD (Booking's captured hold duration)
    |
    +-- payment SUCCESS --> BOOKED
    +-- payment FAILED --> remain HELD until timeout
    +-- payment CANCELLED --> AVAILABLE
    +-- hold timeout --> AVAILABLE
    +-- explicit booking/session termination --> AVAILABLE
```

### Concurrent seat booking
- UI seat availability is not authoritative.
- System re-checks seat state when customer confirms.
- First valid request received by the booking system obtains the seat.
- Later requests for the same seat are rejected.
- Seat acquisition must be atomic.

### Payment
- Electronic payment is processed through an external Payment Provider. Counter cash payment requires authorized Staff confirmation and an auditable cash receipt; it is not represented as a provider callback.
- SePay handles bank transfers; PayPal Sandbox handles Visa/Mastercard card testing. Fake provider tests and external test/live environments remain separate.
- If payment uses a different currency from the Booking, the backend records the expected provider amount/currency and an immutable conversion quote per Payment Attempt, then validates the provider result against that quote.
- Owner decision (2026-11-17, D07): actual online/counter Booking totals include only selected seats at captured Showtime prices. Do not charge the demo service fee or include demo concession amounts. Eligible seat refunds use historical seat prices; no fee/concession refund model is introduced. See [ADR 0014](../adr/0014-reporting-scope-and-price-sources.md).
- The application manages booking/payment workflow and does not act as the bank/card network.
- A Booking may have multiple Payment Attempts, but only one active attempt at a time.
- Retry is allowed after FAILED while the seat hold remains active.
- Duplicate Pay actions must not create duplicate active attempts, charges, or tickets.
- Provider results/callbacks must be authenticated and validated.
- Verify payment reference, booking reference, amount, currency, and expected state.

### Payment states
- **SUCCESS:** If seats are still held, confirm Booking, mark seats BOOKED, generate Ticket.
- **FAILED:** Keep seats HELD until original hold timeout; customer may retry while hold remains active.
- **CANCELLED:** Stop attempt and release seats.
- **UNKNOWN:** Query provider for authoritative status before releasing seats.
- **PENDING:** Keep seats HELD until timeout; then check/cancel provider transaction as appropriate and release seats.
- **Late SUCCESS after hold expiry:** Check whether all required seats are still AVAILABLE. If yes, booking may be confirmed; otherwise do not issue ticket and request appropriate refund/cancellation.

### Tickets
- Successful payment generates a Ticket.
- Ticket contains Movie, Cinema, Showtime, Seats, Customer Name, Booking ID, QR Code, Price.
- Each confirmed Booking has exactly one Ticket/QR for its purchase. Staff confirms group counts; the same QR supports remaining rights after accounting for actual admissions, completed refunds and unresolved refund blocks. Temporary blocking alone is not USED; original purchase history remains intact.
- Customers may request full or partial refunds for their own paid Bookings through Admin review; submitting a request does not directly cancel a Ticket or complete a refund. See the Customer-refund rules below.
- Upcoming tickets remain visible regardless of purchase age.
- Past history is visible through Showtime start + 30*24 hours inclusive, retaining upcoming/open-check-in Tickets regardless of purchase age under ADR 0016.
- 30 days is a visibility rule, not a deletion rule.
- Historical tickets remain valid references when a movie is archived.

### Counter sales — SRS ID-20

Owner decision 2026-11-17 resolves D03: [ADR 0010](../adr/0010-counter-bookings-cash-and-staff-cinema.md) authorizes Staff-assisted purchases for a group currently present, without Customer registration. G8 implementation remains pending.

- Admin assigns each Staff member one Cinema. The backend enforces current assignment for counter creation, cash confirmation and counter Ticket access/printing/reprinting, deriving Location/Cinema through assignment and Showtime/Hall. An unassigned Staff member cannot sell; request-supplied Staff or Cinema fields cannot bypass authorization.
- Create a Counter Booking only for a published Showtime when server time is within that Cinema's check-in window, inclusive at both boundaries. Creation after start is allowed until check-in closes; before opening or after closing is rejected. Do not invent universal opening/closing offsets.
- Record buyer name/contact details, walk-in designation “Vãng lai”, channel and Staff separately. No fake/shared Customer account and no Staff-owned Customer purchase; Customer My Tickets remains principal-owned.
- Acquire only AVAILABLE seats, all-or-nothing, with the server price and the captured `max_seats`/hold duration of ADR 0008. Existing HELD/BOOKED seats are protected even when buyers have not arrived. Split groups above the maximum into separate Bookings; absent later arrivals must buy separately.
- Cash collection is confirmed by authorized Staff with receipt/reference/amount/time/audit and idempotency. Bank transfer requires verified provider payment. Both paths confirm Booking, seats and exactly one Ticket/QR consistently; no false SUCCESS flag or synthetic provider event substitutes for evidence.
- Print/reprint the same Ticket/QR without a new charge, Ticket or admission. Staff separately confirms the entire present group after payment, with server admission/window checks and atomic idempotent audit; issuing or printing a Ticket never performs check-in.
- Check-in may fail after closing even for a valid paid Ticket; a hold/payment cannot extend the admission window. Preserve the purchase and any needed resolution rather than fabricate admission. D03 does not define counter/cash refunds or change D02/D05/D06/D09.

Acceptance specifications: [CTR-01–16](../../tests/test-cases/counter-bookings.md), Not Run until G8/dependent implementation is available.

### Customer-requested refunds — SRS ID-21

Owner decision 2026-11-16 resolves D02 and supersedes the blanket cancellation prohibition and the 2026-10-24 deferral for this workflow. [ADR 0009](../adr/0009-customer-refund-approval.md) records SRS ID-21/BM20/QD54–57 and UC-17/18 as the target; G9 implementation remains pending.

- Customer submits a reason and requested seats for their own paid Booking. The backend verifies ownership, captured payment, eligibility/QR/Showtime/time conditions and calculates the refundable amount; client totals/status are not authoritative.
- Full and partial requests are supported; partial covers fewer than all purchased seats, and one-seat Bookings permit full requests only.
- Admin only reviews Customer-originated requests, rechecking conditions before an auditable approve/reject decision with a reason. There is no arbitrary Admin cancellation/refund permission without a Customer request.
- A submitted or approved request is not a completed refund. Provider processing and uncertain results remain separate from verified completion; repeated requests/decisions/provider events cannot create duplicate effects.
- Reserve the refundable budget atomically; it must be positive and not exceed captured funds minus completed refunds and amounts reserved for other requests. Preserve original purchases/payments/Tickets and audit history.
- Owner decision (2026-11-17, D05), [ADR 0012](../adr/0012-refund-completion-seat-release.md): requested seats stay BOOKED and blocked from check-in through review, processing and uncertainty. Only after Admin approval AND backend-verified successful refund do completion/refund accounting, original Ticket-right revocation and release of exactly the refunded seats commit consistently; approval alone never creates resale availability.
- Error/timeout/PENDING/UNKNOWN retains blocks and reserved budget. Reconcile the original operation instead of issuing another potentially duplicate refund. A request rejected before dispatch, or closed unsuccessfully with evidence of no returned money and no outstanding operation that can still succeed, restores only its blocked rights/budget; seats remain BOOKED, subject to ordinary admission/window checks. Preserve evidence/audit and original purchases.
- Verified provider success followed by a DB failure requires idempotent local completion recovery, not another refund command. Partial refunds leave unrelated seats/rights unchanged; completed refunds cannot be replayed to release another buyer's seats. D06 is resolved below; D09 refund policy/version follows ADR 0016.
- Owner decision (2026-11-17, D06), [ADR 0013](../adr/0013-refund-admission-eligibility-and-counts.md): accept a new refund only before the Booking's first actual admission. Previously recorded pre-entry requests continue while unblocked rights are used; later admission alone does not invalidate those requests. Replaying an existing request is not a new refund; other eligibility checks still apply.
- Immediately usable remaining admissions `E = N - A - R - B`: original purchases N, actual admissions A, successfully refunded seats R, distinct unresolved blocked seats B. All counts must be nonnegative, with no overlaps/double-counted seat blocks; request creation/check-in/refund resolution enforce the invariant atomically. Staff continues to enter a group count without a per-check-in seat identity list.
- E=0 with B>0 means awaiting refund, not permanent USED/QR lock. Safe block removal restores only those rights under normal time-window checks. Once no rights are pending and all retained purchased admissions are consumed, Ticket is USED; a full successful refund has no rights but must not be recorded as fictitious admissions. Keep original N/snapshots and actual A unchanged by refunds.
- System-required payment reversals, including unfulfillable late SUCCESS, remain separate from Customer requests and do not require this Admin-review flow. Refund/cancellation email notifications remain deferred.

### Admin reporting scope — SRS ID-23

Owner decision 2026-11-17 resolves D07: BM22 revenue and BM23 profit reports,
including UC-24 manual inputs/UC-25 viewing/export, are in scope despite the broad
enterprise-operation exclusion in SRS §2.1. External concession revenue B is
recorded by Admin per Cinema/period with source documents/references, occurrence
dates and recorder identity. Costs D/E/G1–G4 remain documented nonnegative manual
inputs. This adds neither inventory management nor payroll calculation nor a full
accounting system. The two demo extras are not a transaction source.

Required data must be complete before profit-report finalization. Missing B/costs
must not silently become zero; explicit recorded zero is distinct. Keep source
trace/input history and count a source amount once in the applicable report/version.
Ticket/payment/cash/refund data comes through authoritative application contracts,
without rewriting purchase transactions. View/export does not mutate transactions.
BM23 formulas remain as SRS: C=A+B, F=C-D-E, G=G1+G2+G3+G4, I=F-G.

Owner decision D08, [ADR 0015](../adr/0015-reporting-recognition-and-closing.md),
uses trusted provider transaction dates for BM22 verified collections/completed
refunds (server collection confirmation for cash), Showtime month for BM23 ticket
net, and occurrence/incurred month for external net B/costs. Use Vietnam calendar
periods and original VND amounts, without current-rate revaluation. Net may be
negative. Popularity counts actual accepted admissions by check-in time, online
and counter; retries/rejected scans/prints add nothing. Close only ended complete
months with no known related unresolved collections/refunds/reversals; preserve
immutable snapshot/filter/cutoff/version/source/actor. Late evidence goes back to
an open source period, or becomes one referenced adjustment in the next open period
when the source period is closed. Views/exports never rewrite closed reports.
Acceptance [REP-01–20](../../tests/test-cases/reporting-recognition-and-closing.md)
is Not Run; implementation is G10. Sandbox/Test Mode/fake/demo is excluded. The live
purchase total excludes both demo concessions and service fee; no tax surcharge
or richer pricing system is created here. Implementation remains G6/G8/G9/G10;
planned acceptance [RPS-01–12](../../tests/test-cases/reporting-price-sources.md)
is Not Run. Full decision: [ADR 0014](../adr/0014-reporting-scope-and-price-sources.md).

### D09 settings, refund deadline, history and routes

Owner decision 2026-11-17, [ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md):
all four settings are positive integers without approved business ceilings;
initialize seats/hold/buffer/refund to 10/10/15/180, durations in whole minutes.
Reject invalid/unrepresentable values without rounding, overflow or partial updates.
Booking captures refund duration/version when its hold is created. Legacy Bookings
missing that snapshot receive a one-time 180-minute transition policy with migration
provenance; preserve any existing genuine snapshot and original purchase/hold facts.

New refund creation requires server time strictly before Showtime.start minus captured
refund duration, plus existing ownership/payment/first-entry/budget checks. Equality
is rejected; accepted requests remain processable after the deadline/Showtime and
later unblocked admissions. This does not authorize counter/cash refunds or constrain
separate Payment-required reversals. Upcoming/open-check-in Tickets remain visible;
after closing, recent history extends through Showtime.start+30×24h inclusive,
then omits without deletion. Replace issuance-date filtering in G7.

Use child workspace routes under /admin and /staff per ADR 0016, no root aliases.
Keep existing Admin URLs; new targets include /admin/showtimes, /admin/settings,
/staff/bookings, /staff/checkin and /staff/create-booking. Backend authorization,
direct loading and public/customer routes remain independent of menu visibility.
Acceptance [SRH-01–18](../../tests/test-cases/settings-refund-history-and-routes.md)
is Not Run; G1/G7/G8/G9 code/database/UI alignment is pending.

### D10 backup and long-term transaction retention — SRS DI-03

Owner decision 2026-11-17, [ADR 0017](../adr/0017-backup-and-long-term-transaction-retention.md):
weekly full backups target RPO ≤7 days/RTO ≤24 hours, with 8 verified weekly and
12 monthly copies; no daily job required. Rotate only after a verified replacement.
Restoration must be exercised in isolation and measured before compliance is claimed.

Completed transaction groups are eligible only when last business activity and last
intentional authorized detail/export access are both strictly over one calendar year
old, excluding future/active/unresolved data. Automated backup/aggregate/maintenance
reads do not count; unknown access evidence is not presumed inactive. Preserve whole
dependent histories and original IDs/snapshots in encrypted external packages with a
searchable primary index. Only remove eligible primary details after complete verified
isolated restoration and a concurrency recheck, preserving FK/reference resolution
and shared masters. Archive packages are retained indefinitely within project scope;
no automatic permanent deletion is approved. Thirty-day display is separate.

Admin can search the retained index and request read-only historical details; a
designated operator supplies them within 24 hours. Application Admin does not gain
infrastructure privileges. Restore/retrieval cannot create new Ticket/admission/seat
rights or change closed reports. Preserve recoverable keys/config/assets and
reconcile post-cutoff payment/refund evidence before affected mutations resume.
G11 infrastructure/contracts and [BTR-01–20](../../tests/test-cases/backup-and-long-term-retention.md)
remain pending/Not Run; [runbook](../setup/backup-and-long-term-retention.md) is planned.

## 4. Epics


1. Identity
2. Catalog
3. Venue
4. Scheduling
5. Booking
6. Payment
7. Tickets
8. Ticket Validation

## 5. Product Backlog

Priority: **M = Must have / MVP**, **S = Should have / Release 2**, **C = Could have**, **W = Won't have in current scope**.  
Story-point estimates are relative: 1, 2, 3, 5, 8.

| ID | Epic | Backlog Item | Priority | Release | Dependencies | Estimate |
|---|---|---|---|---|---|---:|
| ID-01 | Identity | Customer registration | M | MVP | None | 3 |
| ID-02 | Identity | User login and logout | M | MVP | ID-01 | 3 |
| ID-03 | Identity | Password reset | S | R2 | ID-01 | 3 |
| ID-04 | Identity | Role-based access for Customer/Admin/Cinema Staff | M | MVP | ID-02 | 5 |
| CAT-01 | Catalog | Admin creates and edits movie information | M | MVP | ID-04 | 5 |
| CAT-02 | Catalog | Customer browses, searches, filters, and views movie details | M | MVP | CAT-01 | 5 |
| CAT-03 | Catalog | Admin archives a movie with no future showtimes | S | R2 | CAT-01, SCH-01 | 3 |
| VEN-01 | Venue | Admin manages configured Locations, Cinemas, and Halls | M | MVP | ID-04 | 5 |
| VEN-02 | Venue | Admin assigns a predefined Seat Layout to a Hall | M | MVP | VEN-01 | 3 |
| SCH-01 | Scheduling | Admin creates and manages showtimes | M | MVP | CAT-01, VEN-01, VEN-02 | 5 |
| BKG-01 | Booking | Customer views showtimes by Location and Cinema | M | MVP | SCH-01 | 3 |
| BKG-02 | Booking | Customer views seat layout and current seat status | M | MVP | SCH-01, VEN-02 | 3 |
| BKG-03 | Booking | Customer holds selected seats for the captured configured duration | M | MVP | BKG-02, ID-02 | 5 |
| BKG-04 | Booking | System resolves concurrent seat reservations | M | MVP | BKG-03 | 5 |
| PAY-01 | Payment | Customer creates and retries Payment Attempts for a Booking | M | MVP | BKG-03 | 5 |
| PAY-02 | Payment | System processes payment outcomes and reconciles uncertain/late results | M | MVP | PAY-01 | 8 |
| TCK-01 | Tickets | System generates and displays a confirmed Ticket with QR code | M | MVP | PAY-02 | 5 |
| TCK-02 | Tickets | Customer views upcoming Tickets and recent booking history | M | MVP | TCK-01 | 3 |
| TCK-03 | Ticket Validation | Cinema Staff validates customer Tickets using QR codes | M | MVP | TCK-01, ID-04 | 5 |

## 6. Acceptance Criteria

### ID-01 — Customer registration
- Given the customer is not registered, when valid required registration data is submitted, then the system creates an account.
- Given the submitted email already exists, when registration is submitted, then registration is rejected.
- Given required information is missing or invalid, when the form is submitted, then validation errors are shown and no account is created.
- Given email registration succeeds, the system sends a six-digit numeric code and displays six input boxes; the account becomes active only after successful server verification.
- Given a code is invalid or expired, verification is rejected; the customer can request a new code and try again.
- Given Google or Apple ID registration is configured, the customer may use that provider; account activation and role provisioning follow the Identity rules in `AGENTS.md`.
- Given a server-validated Google identity has `email_verified=true`, registration creates an active Customer without a six-digit code. A false/missing claim rejects Google activation. Existing accounts require authenticated explicit linking; an email match alone does not link accounts.

### ID-02 — Login and logout
- Given a registered user enters valid credentials, when login is submitted, then an authenticated session is created.
- Given invalid credentials are submitted, when login is attempted, then authentication is rejected.
- Given an authenticated user selects Logout, when logout succeeds, then the session is terminated.
- Given a seeded Admin or Cinema Staff account enters valid credentials, when login succeeds, then the user receives the correct role.
- Given Google or Apple ID sign-in is configured, provider authentication is validated by the backend before an application session is created.

### ID-03 — Password reset
- Owner decision (2026-11-17, D04) replaces the 2026-10-25 Admin exception: only ACTIVE Customers with their current verified email may request and redeem password-reset tokens. Admin and Cinema Staff are ineligible, including ACTIVE verified accounts; check role at both request and redemption, so old Admin tokens cannot change passwords under the new policy. Customer tokens expire after 30 minutes, are single-use, and successful password changes revoke existing sessions. See [ADR 0011](../adr/0011-customer-profile-and-password-reset-roles.md); G2 code/test alignment remains pending.
- Owner decision (2026-10-20): requests for a missing account report that the account does not exist; accounts whose status is not `ACTIVE` are instructed to contact an administrator. Neither case issues a reset token or sends reset email.
- Active Google-registered Customers without a password receive the same reset email at their current verified email. A valid reset creates a password on the existing Customer account while preserving Google sign-in, Bookings and Tickets.
- The reset email includes a link to the frontend password form with its token already supplied; the customer enters and confirms a new password without copying a token. Opening the link does not consume it.
- Given a registered customer requests password reset, when the request is accepted, then the reset process starts.
- Given a valid reset token and new password are supplied, when reset is submitted, then the password is updated.
- Given an invalid or expired reset token is supplied, when reset is attempted, then the system rejects the request.

### ID-04 — Role-based access
- Owner decision (2026-11-17, D04): only Customer may self-edit name/phone through the profile workflow. Admin/Staff profile mutations are denied server-side, and their UI has no Edit profile action or editable form. This does not affect their independently authorized workspace functions.
- Given a Customer is authenticated, when an Admin function is requested, then access is denied.
- Given an Admin is authenticated, when movie/venue/showtime management is requested, then access is permitted.
- Given Cinema Staff is authenticated, when ticket validation is requested, then access is permitted.
- Given an unauthenticated user requests a protected function, then access is denied.

### CAT-01 — Manage movie information
- Given an Admin submits valid movie data, then the movie is created.
- Given an active movie exists, when valid edits are submitted, then the movie is updated.
- Given movie data is invalid or incomplete, when submitted, then the operation is rejected with validation errors.
- Given an edit conflicts with scheduling constraints, when submitted, then the conflicting change is rejected.

### CAT-02 — Browse/search/filter/view movies
- Given active movies exist, when the catalog is opened, then active movies are displayed.
- Given a customer selects a movie, when the detail page opens, then stored movie details are displayed.
- Given multiple active movies exist, when a search/filter is used, then matching movies are displayed.
- Given a movie is archived, when the active catalog is opened, then the archived movie is not shown as active.

### CAT-03 — Archive movie
- Given a movie has no future showtimes, when Admin archives it, then its status becomes Archived.
- Given a movie has a future showtime, when Admin attempts to archive it, then the operation is rejected.
- Given a movie is Archived, when Admin attempts to create a new showtime for it, then the operation is rejected.
- Given historical tickets reference an archived movie, when viewed, then its historical movie information remains accessible.

### VEN-01 — Manage Locations/Cinemas/Halls
- Given configured Vietnam Locations/Cinemas/Halls exist, when Admin opens venue management, then those entities are available.
- Given a Cinema belongs to a Location, when that Location is selected, then only its Cinemas are available.
- Given a Hall belongs to a Cinema, when that Cinema is selected, then only its Halls are available.
- Given Admin creates or updates a Cinema, then Admin supplies nonnegative check-in opening minutes before Showtime start and closing minutes after Showtime start for that Cinema; missing or negative values are rejected.

### VEN-02 — Assign Seat Layout
- Given predefined layouts exist, when Admin configures a Hall, then a layout can be assigned.
- Given a Hall has no showtimes yet, when Admin changes its layout, then the new layout becomes active.
- Given a Hall has already been used by a Showtime, when Admin attempts to change its layout, then the change is rejected.

### SCH-01 — Create/manage showtimes
- Given an active Movie, valid Location, Cinema, and Hall exist, when a valid showtime is submitted, then the system creates it.
- Given a Hall already has a conflicting showtime, when an overlapping showtime is submitted, then it is rejected.
- Given the previous show starts at 19:00, duration is 120 minutes, and buffer is 15 minutes, when a new show starts before 21:15, then it is rejected with the scheduling reason.
- Given two different Halls in the same Cinema are available, when simultaneous showtimes are created in different Halls, then the system permits them.
- Given a showtime has no confirmed bookings, when Admin removes it, then it is removed.
- Given a showtime has confirmed bookings, when removal is attempted, then the operation is rejected.

### BKG-01 — View showtimes
- Given a Movie has showtimes, when a Customer selects a Location, then available Cinemas and showtimes are shown.
- Given all seats in a showtime are BOOKED, when viewed, then the showtime remains visible, is disabled, and is labeled Sold Out.
- Given all seats are HELD but none are BOOKED, when viewed, then the showtime is not labeled Sold Out and held seats are unavailable.
- Given a showtime has at least one AVAILABLE seat, when viewed, then it can be selected.

### BKG-02 — View seat layout/status
- Given a valid showtime exists, when seat selection opens, then the Hall's configured layout is shown.
- Given a seat is AVAILABLE, when displayed, then it is selectable.
- Given a seat is HELD or BOOKED by another customer, when displayed, then it is unavailable.
- Given the customer's booking has held seats, when they return to the seat page, then those seats remain associated with the active hold.
- Given `max_seats` seats are selected, additional seats cannot be selected until a selected seat is removed; the applicable selection count and limit are displayed.

### BKG-03 — Hold seats
- Given E5 is AVAILABLE, when the customer confirms E5, then E5 becomes HELD for the captured `m_seat_holds` duration from successful server acquisition.
- Given E5 is no longer AVAILABLE when confirmation is processed, then the request is rejected.
- Given a request contains more than the applicable `max_seats` for one Booking, then the server rejects it without creating a hold.
- Given the original captured hold deadline expires without successful confirmation, then seats return to AVAILABLE.
- Given payment FAILS while the hold is active, then seats remain HELD until the original timeout.
- Given the booking/session is explicitly terminated before payment succeeds, then held seats are released.
- Given Admin changes the configuration after a Booking is created, then its captured limit, duration and deadline remain unchanged, including on retry/reload; a newly created Booking uses the new configuration.
- Given Admin changes `m_movie_gap`, then new Showtimes capture the new buffer while existing Showtimes retain their buffer, including when edited; all scheduling conflicts remain validated.

### BKG-04 — Concurrent seat reservation
- Given two customers request the same AVAILABLE seat at approximately the same time, when requests are processed, then exactly one obtains the hold.
- Given one request has acquired the seat, when the second request is processed, then the second is rejected.
- Given a request is rejected, then the customer is informed that the seat is unavailable and can return to seat selection.

### PAY-01 — Payment Attempts
- Given a Booking has active held seats and no active Payment Attempt, when Pay is selected, then one active Payment Attempt is created.
- Given a Booking already has an active Payment Attempt, when Pay is clicked again, then no second active attempt is created.
- Given an active attempt fails while the hold remains active, when the customer retries, then the failed attempt becomes inactive and a new active attempt is created.
- Given a new Payment Attempt is created, when it is sent to the provider, then it remains associated with the same Booking.
- Given bank transfer is selected, then the configured SePay environment is used; given Visa/Mastercard testing is selected, then PayPal Sandbox is used.
- Given provider currency differs from Booking currency, then the provider amount, currency and conversion quote are stored when creating the attempt and remain unchanged on repeated Pay requests. Callbacks are checked against the stored provider values.

### PAY-02 — Payment outcomes/reconciliation
- Given payment returns SUCCESS before hold expiry, when the result is verified, then Booking becomes CONFIRMED, seats become BOOKED, and a Ticket is generated.
- Given payment returns FAILED, when verified, then seats remain HELD until the original hold timeout.
- Given payment returns CANCELLED, when verified, then the attempt stops and seats are released.
- Given payment status is UNKNOWN, when received, then the system queries the provider before releasing seats.
- Given payment remains PENDING until timeout, when timeout is reached, then the system checks or cancels the provider-side transaction as appropriate and releases seats.
- Given SUCCESS arrives after hold expiry, when seats are checked, then the booking is confirmed only if all requested seats are still AVAILABLE; otherwise no ticket is issued and the appropriate refund/cancellation is requested.

### TCK-01 — Generate/display Ticket
- Given payment is confirmed successful, when the Booking becomes CONFIRMED, then a Ticket is generated.
- Given a confirmed Booking has multiple seats, then exactly one Ticket/QR covers all of those seats, with its admitted count initially zero.
- Given a Ticket exists, when the customer opens it, then Movie, Cinema, Showtime, Seats, Customer Name, Booking ID, QR Code, and Price are shown.
- Given a confirmed Ticket exists, the Customer cannot directly cancel it; eligible Customer refund requests follow SRS ID-21 and the Admin-review workflow rather than a blanket rejection.
- Given payment did not complete successfully, then no confirmed Ticket is issued.

### TCK-02 — My Tickets/history
- Given a customer has an upcoming confirmed Ticket, when My Tickets is opened, then it remains visible regardless of purchase age.
- Given check-in has closed and server time is at or before Showtime.start + 30*24 hours, normal history includes the owned past Ticket regardless of purchase age.
- Given server time is after both check-in close and Showtime.start + 30*24 hours, omit the past Ticket from normal history without deleting it.
- Given a Ticket references an archived Movie, when opened, then historical Movie information remains accessible.

### TCK-03 — Ticket validation
- Given Cinema Staff is authenticated and scans a valid QR for the current showtime, then display original purchased count, actual admitted count, successfully refunded and blocked counts, and immediately usable remaining admissions E under ADR 0013.
- Given staff confirms a positive integer group count no greater than remaining admissions, then the count is added atomically and the accepted check-in is recorded with staff and time.
- Given a Booking has five purchased seats and three people have checked in, when two people arrive later with the same QR, then they can check in and the Ticket becomes fully used.
- Given a Ticket has remaining admissions and has been partially used, then its QR remains usable for later groups at the valid showtime.
- Given all retained purchased admissions are consumed with no unresolved blocked rights, then the Ticket is USED. Without refunds/blocks this is the original admitted count equals purchased count rule. E=0 due to pending blocks does not permanently lock the QR; full refund is distinct from actual usage.
- Given the requested count exceeds remaining admissions or is not a positive integer, then the check-in is rejected without consuming admissions. Staff can confirm a smaller group within the allowance; excess people are refused entry.
- Given the QR code is invalid or unknown, when scanned, then the system rejects it.
- Given the Ticket is fully used, when scanned again, then the system reports it as already used and admits no more people.
- Given the Ticket belongs to another showtime, when scanned for the current showtime, then the system rejects it.
- Given concurrent check-ins/refund creation or resolution use the same Booking, then they cannot exceed immediately usable rights or both admit/refund the same allowance. If first entry wins a race, reject the new refund; if the refund wins, restrict entry to unblocked rights.
- Given an accepted check-in request is retried with the same request ID and payload, then the original result is returned without consuming admissions again. A new group uses a new request ID with the same QR.
- Given a request ID is reused with different data, then it is rejected without changing the admitted count.
- Given the current server time is inside the Cinema's configured window relative to Showtime start, including its boundaries, then valid group check-in may proceed.
- Given current server time is before opening or after closing, then check-in is rejected and no admissions are consumed, including for a group arriving after an earlier partial check-in.
- Given two Cinemas have different check-in settings, then each Ticket uses the settings of its own Cinema.

## 7. Non-Functional Requirements

| ID | Requirement |
|---|---|
| NFR-01 | Payment communication shall use secure transport. Provider callbacks shall use signature/authentication verification. The system shall validate payment reference, booking reference, amount, currency, and expected state before accepting a result. |
| NFR-02 | Passwords shall be stored using secure password hashing and never plaintext. |
| NFR-03 | Seat reservation must be atomic so a seat cannot be successfully HELD/BOOKED for two customers. |
| NFR-04 | Under planned test load, seat-availability requests should complete within 2 seconds at the 95th percentile. |
| NFR-05 | MVP should support at least 50 concurrent customer booking sessions during testing/demo. |
| NFR-06 | Each Payment Attempt must be idempotent: repeated requests for the same attempt must not cause duplicate charges or duplicate ticket confirmation. |
| NFR-07 | Historical Bookings/Tickets must preserve Movie, Showtime, Cinema, Hall, and Seat Layout relationships after Movie archival. |
| NFR-08 | A Hall's Seat Layout must remain immutable after it has been used by a Showtime. |

## 8. MVP Scope

MVP includes:
- Customer registration
- Login/logout
- Role-based authorization
- Admin movie management
- Movie browsing/details/search/filter
- Location/Cinema/Hall data
- Hall seat-layout configuration
- Showtime creation and validation
- Showtime browsing
- Seat availability and selection
- Seat holds for the captured configured duration
- Concurrent seat reservation handling
- Payment attempts/retries
- Payment failure/pending/unknown/late-result handling
- Ticket generation
- My Tickets
- Cinema Staff QR validation

Release 2:
- Password reset
- Movie archiving and related lifecycle management

## 9. Testing-Oriented Scenarios

These are candidate E2E/functional scenarios, not separate product stories:

1. Successful registration.
2. Duplicate-email registration.
3. Invalid login.
4. Customer attempts Admin function.
5. Admin creates valid movie.
6. Invalid movie data.
7. Customer searches/filters movies.
8. Customer views movie details.
9. Admin creates valid showtime.
10. Overlapping showtime.
11. Showtime violates duration + captured buffer, including a 15-minute fixture.
12. Simultaneous shows in different halls.
13. Customer views available showtime.
14. Customer views Sold Out showtime.
15. Customer holds seats for the captured duration, including the initial 10-minute configuration.
16. Seat hold expires.
17. Payment fails; seats remain HELD until timeout.
18. Payment succeeds; seats become BOOKED and Ticket is generated.
19. Two customers attempt the same seat concurrently.
20. Customer clicks Pay twice.
21. Payment returns CANCELLED.
22. Payment returns UNKNOWN and provider status is queried.
23. Payment remains PENDING until timeout.
24. Payment SUCCESS arrives after hold expiry.
25. Customer reopens upcoming Ticket.
26. Cinema Staff checks in a partial group, then later arrivals use the same QR until all admissions are consumed.
27. Cinema Staff scans a fully used QR code or requests more admissions than remain.
28. Cinema Staff scans a ticket for the wrong showtime.
29. Concurrent check-ins and retries of the same request cannot exceed or double-count purchased admissions.

## 10. Key Risks / Open Decisions

- Payment Provider behavior for UNKNOWN/PENDING/late SUCCESS must be verified against the actual API.
- Refund vs. cancellation semantics depend on provider capabilities.
- The initial Showtime buffer is 15 minutes; Admin changes apply only to newly created Showtimes under ADR 0008.
- 50 concurrent sessions and 2-second p95 are project test targets, not universal requirements.
- Explicit browser-close detection can be unreliable; the original captured hold timeout is the ultimate safety mechanism.
- Real payment credentials/card data should not be stored by the application.

## 11. Project Boundary

The system is a **web application**, not an Android application.

TestCafe automates browser-based E2E tests. The product backlog describes movie-ticket system behavior. TestCafe work should be represented as testing/implementation tasks attached to backlog stories, not as product features.
