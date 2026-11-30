# G4 Scheduling runtime contract

SRS ID10/11, BM11/12, QD25-29, UC22/12; business rules 5-14 and ADR0008/0016.
Scheduling owns Showtime mutations. Catalog exposes ScreeningMovies; Venue exposes
ScreeningVenues; Booking exposes ScreeningInventory and BookingSettings. All local
writes join the Scheduling transaction; no cross-module repository/table reads.

Owner UI refinement 2026-11-30: public Showtime filters contain only an accessible
Cinema selector, without a visible label. Location comes from SiteHeader and its
existing location-selection event; changing it resets Cinema/page while retaining
Movie/date. Date selection uses the five day tiles only, with no duplicate date
input or Refresh showtimes button. Dates before today in Vietnam or malformed
date links are normalized to today before any query, resetting pagination. The
day boundary is refreshed every minute and on tab visibility changes; future deep
links remain usable. Query/Cinema failures retain explicit retry actions. These
are public presentation rules; Admin scheduling and server purchase checks remain
unchanged.

## Admin contract

- ADMIN/CSRF POST `/api/v1/admin/showtimes` returns 201. Input is
  `{movieId,locationId,cinemaId,hallId,startsAt,basePrice,status}`. StartsAt requires
  an explicit UTC offset and PostgreSQL microsecond precision. The UI explicitly
  interprets datetime inputs in Vietnam, UTC+07:00. Status is DRAFT or PUBLISHED;
  price is exact positive VND fitting numeric(14,2), without rounding excess scale.
- PUT `/{id}` accepts the same metadata plus positive whole `expectedVersion`;
  an existing REMOVED state may also be retained/reactivated subject to eligibility.
  POST `/{id}/remove` takes `{expectedVersion}` and performs logical removal.
  Retrying removal of an already REMOVED row has no new effect.
- GET supports `locationId`, `cinemaId`, `movieId`, `on` (Vietnam calendar date),
  and bounded `page`/`size` (default 20, maximum 100), ordered startsAt/UUID.
- DTOs include complete hierarchy, start/end/buffer end, exact price/currency,
  status, captured buffer/settings version and server-controlled edit version.
  Missing resources return 404, invalid input 400, version/state conflicts 409.
  All responses are no-store; errors include requestId through the shared envelope.
- `/admin/showtimes` is a child of the existing Admin layout and safe login return
  route. Dependent Movie/Location/Cinema/Hall choices, empty/retry states, captured
  buffer display, edit and removal confirmation use real APIs.

Creation locks the current settings version, Catalog Movie and Venue Hall. Database
preparation captures the same locked version; edits retain the original settings
and buffer. Moving an unused screening to another Hall atomically replaces its
inventory from predefined physical seats. Once any Booking history exists, a Hall
move is blocked to preserve original physical-seat relationships. The old Hall's
lifetime layout lock is never cleared. Logical removal retains inventory/history.

V9 introduces optimistic Showtime versions (existing rows start at baseline 1),
and narrows the previous blanket inventory-deletion guard to truly unused AVAILABLE
allocations with no Booking history. It preserves prior migration sources and data.
Application overlap validation holds the Hall lock and compares half-open intervals
using each preceding screening's retained buffer and the proposed screening's own
captured buffer. A metadata-only historical edit preserves its stored end time.
`SCHEDULE_CONFLICT` responses identify up to 20 conflicting IDs/Movie/Hall IDs,
start/end and buffer-end times; the form displays these in Vietnam time and retains
the submitted fields. Different Halls remain independent. The existing PostgreSQL
range exclusion is the final guard, separately tested without application checks.
QD27 uses an exclusive per-Showtime transaction advisory gate before application
mutation locks; Booking and Payment writes acquire the shared gate. Booking-owned
ScreeningInventory and Payment-owned ScreeningPayments expose protection checks:
confirmed purchases, live HELD allocations and CREATED/PENDING/UNKNOWN attempts
reject edits and removal. Direct SQL UPDATE/DELETE uses a nonblocking exclusive
gate and requires READ COMMITTED, preventing deadlocks and stale repeatable-read
checks. Rejected busy direct writers must retry the complete transaction.

V10 stores immutable Screening revisions and Booking revision references, with
explicit G4_BASELINE provenance for existing rows, preserving all original rows.
Payment starts and Booking confirmation validate the captured revision and actual
server-time deadline, including transactions begun before expiry. Unresolved
financial results may still be recorded after expiry; fulfillment of a changed
screening is rejected. Admin Booking history resolves its original Movie through
these contracts. V11 derives required Movie/Hall foreign keys from revision JSON,
retaining historical references without a separately editable source of truth.
See ADR0020.

## Public query and real-ID navigation (item 4)

Anonymous GET `/api/v1/showtimes` requires `movieId` (UUID), accepts `locationId`,
`cinemaId`, `on` (ISO Vietnam date, default server today), `page` (default 0) and
`size` (default 20, maximum 100). Responses contain `{items,total,page,size,serverTime}`
ordered by start/UUID. The date interval is [Vietnam midnight, next midnight).
Only active-Movie PUBLISHED screenings strictly after server time are returned;
unknown/archived Movies return 404 and malformed filters return 400. A mismatched
Location/Cinema or nonexistent venue yields an empty list. No independent Movie
Location flag or assignment is introduced.

Each public record contains real Movie/Location/Cinema/Hall IDs and names, start/end,
exact base price/currency, and Booking-owned `{total,available,held,booked,status}`.
`SOLD_OUT` requires a nonempty inventory entirely BOOKED; it remains visible and
disabled. Zero available with HELD or empty inventory is TEMPORARILY_UNAVAILABLE;
mixed AVAILABLE inventory remains selectable. These are derived display values,
not persisted business states. Reads use one repeatable-read transaction and batched
contracts, expose no buyer/Booking/payment identifiers and perform no writes.

Inventory HELD rows remain temporary until Booking's authoritative release commits,
including overdue rows awaiting expiry/reconciliation. Public readers never claim
those seats are AVAILABLE or cancel unresolved payment based only on a deadline.
G5/G6 still own the expiry worker and payment reconciliation.

GET `/api/v1/showtimes/{id}` returns `{screening,serverTime}`, rechecking the same
publication/start/Movie eligibility and availability. Both endpoints are no-store
with correlated error envelopes. All-BOOKED details are readable, not purchasable.

Movie details now display real filtered/paginated Showtimes with refresh, loading,
empty/error/retry states. Filter changes preserve Movie and reset pagination;
Location changes clear Cinema. Times use Vietnam explicitly, independent of browser
timezone. Only AVAILABLE screenings link to `/seat-selection?showtime=<real UUID>`.
That handoff re-reads real server details, never falls back to demo inventory, and
explicitly states that seat booking is unavailable/no reservation exists until G5.
Existing demo routes without a real ID remain separate pending G5 replacement.

## Verification

`node tests/test-data/run-g4-checks.mjs` uses only fixed disposable `g4_tests` and
`g4_browser_tests` on loopback port 15433. It packages with JDK21, runs native HTTP
checks and TestCafe against a separate real Spring/Vite instance. `--backend-only`
omits the browser. Evidence is ignored under `artifacts/g4-e2e/`.
