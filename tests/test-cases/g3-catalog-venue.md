# G3 Catalog and Venue acceptance

SRS ID-04/06-09, BM07-10, QD16-24, UC11/19-21; NFR07/08.
Business rules 5-7 and ADR0005/0008/0016 apply.

| Case | Preconditions / action | Expected | Verification |
|---|---|---|---|
| G3-01 | Admin edits metadata, then submits fractional duration | Metadata persists; invalid edit has no effect | G3IntegrationTests |
| G3-02 | Edit duration with adjacent screenings or a confirmed purchase | Conflict rolls back all fields/genres/timings; exact adjacency allowed; captured buffer retained | G3IntegrationTests |
| G3-03 | Archive with future published/draft screening; remove unused draft and retry | Future blocks archive; retry after removal archives; archived Movie rejects new screening | G3IntegrationTests |
| G3-04 | Edit Movie referenced by issued Ticket | Purchase snapshot/relationships remain identical | G3IntegrationTests |
| G3-05 | Customer/Staff mutation, Admin without CSRF, missing Movie | 403/403/404 respectively, no changes | G3IntegrationTests |

First five API/database cases passed on isolated PostgreSQL 17 on 2026-11-28.
Public-catalog and Venue cases follow in their delivery commits. Browser integration
is tracked separately; these API tests do not establish browser acceptance.

| G3-06 | Admin creates Movie; anonymous searches by title/genre, reads ID/slug and genre list | Real stored metadata; missing/archived returns 404; bounded pages | Native HTTP + TestCafe |
| G3-07 | Archive from an observed Admin search | Search refreshes without navigation; active details become 404 | TestCafe + cache regression |

2026-11-28: native HTTP/catalog case passed; real-backend TestCafe passed one full
create/edit/catalog/details/archive workflow. No mock APIs were used.
