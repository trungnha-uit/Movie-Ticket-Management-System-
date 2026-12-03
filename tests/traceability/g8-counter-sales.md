# G8 verification

| Cases | Evidence and limits |
|---|---|
| CTR-01 through CTR-03 | Native API checks Staff assignment, Customer/Admin denial, CSRF, original Cinema scope and a walk-in Booking with null Customer ID. The browser exercise uses real hold and cash endpoints. |
| CTR-04 and CTR-05 | Native fixtures reject creation before opening and allow a published Showtime five minutes after start. The persistence rule checks both inclusive endpoints. Exact-boundary and status-variant matrices were not executed independently for G8. |
| CTR-06 | Native transactions race an online and counter request for the same two seats. Exactly one hold survives. |
| CTR-07 and CTR-08 | Native API checks one cash receipt, one reporting source, no fake Attempt for cash, replay, and a separate verified transfer. The tested transfer uses an authenticated fake provider, with an initial PENDING response. |
| CTR-09 and CTR-10 | G5 hold validation and captured-policy checks cover the shared mechanism. The G8 flow validates distinct seats, buyer details and server pricing. The browser checks a real seat selection. The full G8 invalid-input and timeout matrices were not independently rerun. |
| CTR-11 and CTR-12 | Native API checks duplicate Ticket reads and denial after reassignment. The browser invokes the print action twice and verifies that the same Ticket and QR persist and no admission is consumed. Physical printer and native print-dialog failure were not tested. |
| CTR-13 through CTR-15 | Native API and SQL check separate whole-group admission, replay, rejection before payment, and rollback of a partial Counter admission. The same G7 persistence transaction enforces the Cinema closing time. G7`s late group and replay checks run in the schema suite. |
| CTR-16 | Native Admin updates use the observed version. Stale updates conflict. After reassignment, the old Ticket is inaccessible and original Cinema remains on the Booking. Two actual assignments produce two audit rows. |

- `node tests/test-data/run-g6-checks.mjs` passed 23 native/provider tests and built the backend package.
- `node tests/test-data/check-database-alignment.mjs` passed 69 checks including V15, a cash rollback guard, a whole-group guard and existing online behavior.
- `node tests/test-data/run-g6-e2e.mjs` passed 4 TestCafe flows, including the counter cash sale, repeated printing and whole-group entry. The isolated database contained exactly one receipt, one collection, one Ticket and one accepted admission audit for two people.
- Admin Booking, Admin Dashboard and My Tickets regression passed 11 JUnit tests.
- Frontend lint/build and generated OpenAPI and schema checks passed.

The repositories used for testing were local PostgreSQL 17 and PGlite. V14/V15
were not applied to remote Supabase. No live transfer or printer was used.
