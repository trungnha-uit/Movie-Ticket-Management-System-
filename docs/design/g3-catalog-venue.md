# G3 Catalog and Venue runtime contract

G3 uses the existing Spring session, ADMIN authorization and CSRF mutation policy.
Source ownership remains Catalog, Venue and Scheduling; no browser database access.

## Catalog

- `GET /api/v1/movies?page=0&size=20&search=&genre=` is anonymous, ACTIVE only,
  with deterministic lower(title)/UUID order; returns items/total/page/size.
  Page is nonnegative, size 1-100, search up to 200 characters, genre up to 80.
  Search is literal case-insensitive title/slug matching; genre accepts name or slug.
- `GET /api/v1/genres` returns name/slug labels used by ACTIVE films only.
- `GET /api/v1/movies/{idOrSlug}` returns ACTIVE details or 404 for missing/archived.
- Admin edit/archive follow [Admin Movies](admin-movies.md). These retain validated
  complete metadata, poster upload and genre normalization from the create contract.
  Edit uses PUT and the complete create payload. Archive needs no body or business
  key: repeating the same state transition does not create another effect.
- Discovery uses the first four real catalog records; the list uses server search,
  genre and pagination. Detail URLs retain `/movie-showtime?movie=slug`, displaying
  real metadata. No fake screening/seat selector is generated for a real film.
  Published Showtime integration remains G4; acquisition and checkout remain G5/G6.
- Empty, loading, network failure/retry and missing-detail states are explicit.
  Admin cache invalidation reloads observed searches as well as the default page.

These are concrete G3 revisions of the G0 design: offset pagination follows the
existing Admin list convention rather than the planned cursor, edit uses PUT
instead of PATCH, and archive uses a naturally idempotent state transition rather
than a version/key request. Generated G0 OpenAPI marks the actual Catalog/Venue
operations `implemented-g3`; remaining packages keep their separate target status.
Module errors carry `{code,message,requestId}` with no-store. Invalid path/query
types are sanitized 400 responses; security checks remain in Spring's filter chain.

## Venue

`/admin/venues` is a child of the existing Admin layout and a permitted same-origin
login return URL. It provides Location/Cinema create/edit, Hall create/rename,
predefined-layout assignment and seat previews. Cinema edits preserve the selected
Location; Hall edits preserve its Cinema. A mismatched parent is a conflict rather
than an implicit move of historical venue identity.

- Public GET `/api/v1/locations`, `/api/v1/cinemas?locationId=` and
  `/api/v1/cinemas/{id}/halls` return configured arrays. No geographic guesses.
- ADMIN GET `/api/v1/admin/venues` returns a coherent locations/cinemas/halls/layouts
  snapshot; `/api/v1/admin/layouts` lists predefined templates and positions.
- ADMIN POST `/api/v1/admin/layouts` accepts `{name,seats}` and returns the new
  layout (201). The editor shows a screen above row A on a 13-by-13 grid. Select
  one to 169 distinct seat codes in A1–M13 and enter a unique name. The server
  derives each row and column, stores zero-based grid coordinates, and commits
  the template and its positions together. Gaps produce no positions or seats.
  The new layout is selected in the new Hall form and is available for reuse.
- ADMIN POST `/api/v1/admin/locations`, `/cinemas`, `/halls` creates a record (201).
  Location input is `{name,code}`. Cinema input is
  `{locationId,name,address,opensBeforeMinutes,closesAfterMinutes}`. Hall input is
  `{cinemaId,layoutId,name}`. Both Cinema offsets are mandatory, nonnegative int32
  whole minutes, with no default supplied by the API or UI.
- PUT corresponding `/{id}` edits Location/Cinema; Hall PUT accepts
  `{cinemaId,name}` for a name change. PUT `/api/v1/admin/halls/{id}/layout`
  accepts `{cinemaId,layoutId}` and atomically replaces physical seats from exactly
  the predefined positions before first Showtime use. Assigning the same template
  is a no-op preserving seat IDs. The request never accepts arbitrary seat positions.
- Invalid input is 400, missing parent/layout/resource 404, duplicate name/code,
  wrong parent or prohibited layout change 409. All mutations require CSRF.
  Responses are no-store. Customer/Staff cannot read or mutate Admin resources.
- Existing templates can still be assigned and retain their original coordinates.
  Layout creation uses the installed Venue tables. The browser runner also
  provisions a synthetic two-seat template in its isolated database.
- Optional `locationId` on public Movie search derives Hall IDs through Venue,
  Movie IDs through Scheduling's non-removed Showtimes, then filters Catalog.
  The header reads configured Locations and offers All locations; no independent
  Movie-Location table or flag exists. G4 owns full public Showtime queries.

These concrete Venue arrays and field names supersede the proposed G0 page/DTO
shapes for implemented operations, like the Catalog revisions described above.

## Verification

V1's lifetime `layout_locked_at` marker and physical-seat/template guards are
retained, including after the last draft/removed Showtime is deleted. API layout
changes hold the Hall lock before testing that marker. The lock is permanent;
reassigning the exact same layout preserves seat identity without rebuilding.
Cinema offsets remain independently editable after Hall layout locking, as
required for each new arriving group's current admission window.

V8 fixes an older persistence exception that allowed inserting a REMOVED Showtime
for an archived Movie. A new BEFORE INSERT trigger runs after `prepare_showtime`,
preserving its established lock order and rolling back all preparation effects
on rejection. Existing archive/duration triggers use `clock_timestamp()` captured
at invocation; a transaction crossing Showtime start cannot rewrite past timings
or incorrectly apply its earlier transaction time. V8 adds no tables or data writes.
Use it once after V7; preserve applied sources. No live upgrade is performed here.

`node tests/test-data/run-g3-checks.mjs` prepares only disposable `g3_tests` and
`g3_browser_tests` on the existing `movie-ticket-g1-tests` PostgreSQL container.
It packages with Java 21, executes native backend tests, starts a separate backend
and Vite, and runs `g3-live.test.js` with TestCafe/Chrome. `--backend-only` omits
the browser. No live database, provider or external poster service is required.
Evidence is under ignored `artifacts/g3-e2e/`, including native/build logs, browser
JSON/screenshots and populated V8 upgrade fingerprints for all 43 application tables.
The guarded harness applies V8 only to its explicitly named disposable V7 databases;
it refuses to replay earlier migrations. It never upgrades a deployed database.
`--unit-regression` excludes startup/live-DB smoke and other integration/persistence
suites. `--ui-regression` runs page-recovery/Admin Movie/dashboard with mocked APIs;
those results establish frontend regression only, separately from real G3 acceptance.
