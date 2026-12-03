# G7 verification

| Requirement and cases | Executed evidence |
|---|---|
| ID-18 and SRH-11 through SRH-14 | MyTickets/QR unit tests cover Showtime +720h equality and just after, upcoming and extended Cinema windows, scope, refund-block status and original QR. The real backend TestCafe recovers a G6-issued QR via My Tickets. |
| VAL-01 through VAL-07 | Read-only preview verified against PostgreSQL. SQL fixtures cover 5-seat 3+2 admission, excess, unknown and wrong Showtime, fully used, and unchanged BOOKED seats. TestCafe verifies scanner-style Enter and the group flow. |
| VAL-08, VAL-09 | Isolated SQL verifies zero-count rejection. Native MockMvc races two authenticated Staff confirmations against the last remaining admission. Exactly one succeeds. |
| VAL-10 through VAL-13 | Native and isolated SQL verify original receipt replay, changed-count key conflict and audit row count. MockMvc exercises CSRF, assignment, and Customer/Admin denial. TestCafe simulates a lost confirmation response and checks key reuse. |
| VAL-14 through VAL-18 | MockMvc verifies early rejection and configured opening. Isolated SQL verifies late new group rejection, replay after closing and invalid Cinema offsets. Exact opening and closing instants were not exercised against the live wall-clock SQL function. |
| RAD rights | Isolated PostgreSQL exercises admission with pending blocks, awaiting-refund exhaustion, completion and safe block removal. My Tickets unit tests verify display of the blocked status. The G9 HTTP workflow remains separate. |

Executed locally with isolated PostgreSQL 17 and PGlite. No remote Supabase
migration or real provider operation was performed. The browser checks use
Chrome headless at desktop and mobile widths. The real backend suite uses the
authenticated fake provider. Physical keyboard-mode scanner hardware was not
available for testing.

- `node tests/test-data/run-g6-checks.mjs` passed (21 backend tests).
- `node tests/test-data/run-g6-e2e.mjs` passed (3 TestCafe flows including Staff admission from the issued QR).
- `PAGE_TEST_SUITES=account,staff-check-in` with the page runner passed (10 TestCafe checks).
- MyTicketsTests and TicketQrTokensTests passed (7 tests).
- `node tests/test-data/check-database-alignment.mjs` verifies schema, rights and receipt cases (67 checks).
- Frontend lint and build passed. Generated OpenAPI and consolidated schema checks passed.

Browser screenshots and logs are under the ignored `artifacts/` directory.
