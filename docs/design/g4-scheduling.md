# G4 Scheduling runtime contract

SRS ID10/11, BM11/12, QD25-29, UC22/12; business rules 5-14 and ADR0008/0016.
Scheduling owns Showtime mutations. Catalog exposes ScreeningMovies; Venue exposes
ScreeningVenues; Booking exposes ScreeningInventory and BookingSettings. All local
writes join the Scheduling transaction; no cross-module repository/table reads.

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
Native QD27 race protection is delivered in item 3; existing purchase guards remain active.

## Verification

`node tests/test-data/run-g4-checks.mjs` uses only fixed disposable `g4_tests` and
`g4_browser_tests` on loopback port 15433. It packages with JDK21, runs native HTTP
checks and TestCafe against a separate real Spring/Vite instance. `--backend-only`
omits the browser. Evidence is ignored under `artifacts/g4-e2e/`.
