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
than a version/key request. The generated G0 OpenAPI remains a design baseline;
this document describes the implemented operations and their actual payloads.

## Verification

`node tests/test-data/run-g3-checks.mjs` prepares only disposable `g3_tests` and
`g3_browser_tests` on the existing `movie-ticket-g1-tests` PostgreSQL container.
It packages with Java 21, executes native backend tests, starts a separate backend
and Vite, and runs `g3-live.test.js` with TestCafe/Chrome. `--backend-only` omits
the browser. No live database, provider or external poster service is required.
Evidence is under ignored `artifacts/g3-e2e/`; database/schema changes are not
automatically applied to an already initialized database.
