# G3 Catalog and Venue acceptance

SRS ID-04/06-09; BM07-10; QD16-24; UC11/19-21; NFR07/08.
Business rules sections 5-7/18-20 and ADR0005/0008/0016/0018 apply.
All fixtures are synthetic and all write tests use explicitly guarded local DBs.

| Case | Preconditions / action | Expected | Verification |
|---|---|---|---|
| G3-01 | Admin edits metadata, then submits fractional duration | Valid metadata persists; invalid edit writes nothing | G3IntegrationTests |
| G3-02 | Change duration with adjacent screenings or confirmed purchase | Entire edit rolls back on conflict, exact adjacency allowed, captured buffer retained | G3IntegrationTests |
| G3-03 | Archive with future published/draft screening; remove unused draft and retry | Future blocks archive, archive after removal succeeds | G3IntegrationTests |
| G3-04 | Edit/archive a Movie referenced by issued Ticket | Original snapshot, QR bytes and purchase relationships unchanged | G3IntegrationTests + G3PersistenceTests |
| G3-05 | Customer/Staff mutation, Admin without CSRF, missing Movie | 403/403/404, no changes | G3IntegrationTests |
| G3-06 | Admin creates Movie; anonymous searches by title/genre and reads ID/slug | Stored metadata and active genres; missing/archived 404; bounded pages | Native HTTP + real TestCafe |
| G3-07 | Archive from an observed Admin search | Visible search refreshes, active details become 404 | Real TestCafe + cache regression |
| G3-08 | Create Location/Cinema/Hall, assign template, rename Hall | Correct parents and exact physical-seat mapping/counts | Native HTTP + real TestCafe |
| G3-09 | Duplicate code/name, missing parent/layout, wrong Hall-Cinema, wrong role/CSRF | 409/404/409/403 respectively; no partial writes | G3IntegrationTests |
| G3-10 | Catalog at new Location before/after adding Showtime | Empty before, derived Movie membership afterward | G3IntegrationTests |
| G3-11 | Create/edit Cinema with missing, null, negative, fractional, overflow, zero and maximum offsets | Invalid input leaves every field unchanged; 0 and int32 maximum allowed; other Cinema unchanged; no fallback | Native HTTP/DB + real TestCafe |
| G3-12 | Use Hall in DRAFT/REMOVED Showtime then delete last Showtime | API, physical-seat/template guards and lifetime marker prevent layout changes/unlock; same-layout retry preserves seat IDs | Native HTTP/DB + real TestCafe |
| G3-13 | Assign layout versus first Showtime; archive versus new Showtime on independent connections | Observed row-lock contention serializes effects; winning layout has complete seats; archived Movie gets no new screening | G3PersistenceTests |
| G3-14 | Insert DRAFT/PUBLISHED/REMOVED Showtime for archived Movie | Every state rejected; failed preparation leaves unused Hall unlocked | Native PostgreSQL + isolated SQL |
| G3-15 | Admin creates a named layout with A1, A3 and M13 using the 13-by-13 editor, then creates a Hall | Screen above row A, toggle seats, preserve gaps, assign the saved template and materialize exactly three seats. Empty, invalid and duplicate positions, duplicate names, non-Admin access and missing CSRF are rejected | Native HTTP/DB + real TestCafe |
| G3-15 | Transaction begins before Showtime start and edits/archives after exact recorded boundary | Current server time governs; past screening timing/snapshots unchanged | G3PersistenceTests |

Case groups share executable tests; counts must not be added across overlapping
suites. [Delivery report](../../docs/reports/g3-implementation.md) records final
execution counts and limits. Mocked UI regression is separate from the three
real-backend browser workflows. G4-G11/provider/live deployment remain separate.
