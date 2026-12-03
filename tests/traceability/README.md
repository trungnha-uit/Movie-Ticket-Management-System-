# Traceability

Admin Staff provisioning (ADM-M12/13, ADR 0022) maps to
`AdminManagementSecurityTests`, the Staff provisioning case in
`G6IntegrationTests` on isolated PostgreSQL, and the `admin-dashboard`
TestCafe workflow. On 2026-12-03, 8 backend cases and all 18 Admin browser
cases passed. The browser test covers the conflict and success UI with a
mock API. The native test covers concurrent duplicate submission, the fixed
Staff role, the password hash, login and a missing Cinema assignment.

[G10 reporting, Excel and actual admissions verification](g10-reporting.md).

[G9 Customer refunds and settlement verification](g9-customer-refunds.md).

[G7 My Tickets and Staff check-in verification](g7-ticket-validation.md).

2026-11-30: BKG-UI-01–03 in [page recovery cases](../test-cases/page-recovery.md)
cover the presentation of ID11–15/BM12–15 on the real Showtime → seats → checkout
routes. `booking-layout.test.js` uses mocked API responses to check desktop/mobile
header clearance, scoped control styles, page scrolling and mobile seat selection.
Three layout cases, two public Showtime filter/recovery cases and six existing
page-recovery cases passed;
frontend lint/build passed. This evidence does not replace G5/G6 API, transaction
or provider acceptance. Screenshots are under ignored `artifacts/page-recovery-e2e/`.

2026-11-28: [G5 Booking](g5-booking.md) maps ID12–14/BM13–14/QD30–35 to
real seats, atomic acquisition/replay, expiry/end and browser recovery. Native,
HTTP and real-browser evidence is recorded separately in the
[delivery report](../../docs/reports/g5-implementation.md); provider reconciliation
remains G6 and counter concurrency remains G8.

2026-11-28: [G4 Scheduling](g4-scheduling.md) maps ID10/11, BM11/12, QD25-29
to Admin mutations, QD27 transaction gates and public Booking-owned availability.
The [delivery report](../../docs/reports/g4-implementation.md) records native API/
database checks, real TestCafe and mocked UI recovery checks separately. G5 holds,
G6 provider integration and live rollout remain outside that evidence.

2026-11-28: [G3 Catalog/Venue](g3-catalog-venue.md) maps SRS ID06-09 and
NFR07/08 to native HTTP/DB/race cases and real-backend TestCafe. The
[delivery report](../../docs/reports/g3-implementation.md) records final results,
V8 populated-upgrade fingerprints and remaining rollout/G4-G11 limits.

2026-11-25: [G2 Identity regression](g2-identity.md) records native backend,
clock/security and TestCafe execution by case/layer. It supersedes older G2
Not Run labels only for the explicitly executed scope; live-provider/deployment
checks and unrelated Ticket admission/history remain separate.

2026-11-19: [Identity role-boundary correction](../../docs/reports/identity-role-boundaries-2026-11-19.md)
records executed reset/verification/Google checks for IAR-05–11 and ADR 0006/0011.
Profile/email-change and role-boundary browser cases are not declared complete.

G0 design baseline 2026-11-18: [SRS → application contract → acceptance mapping](g0-contract-mapping.md)
covers the 23 functional IDs and identifies planned case/automation gaps. It does
not change execution results or complete G1–G11.

Owner policy 2026-11-18: [ECH-01–12](../test-cases/email-change.md) maps
SRS ID-05/BM06/QD15/UC-10 to ADR 0019 and the G0 email-change OpenAPI operations.
All Not Run; G2 implementation remains pending. REP-20 now explicitly covers
CASH/BANK_TRANSFER/CARD/ALL under the clarified BM22 filter decision.

Live deployment 2026-11-17: [deployment report](../../docs/database/supabase-deployment-2026-11-17.md)
records native PostgreSQL read/guard verification after migration 20261117152331:
42 RLS-enabled application tables, original-column fingerprints preserved for 22
baseline tables, private recovery permissions, invoker views and configuration guards.
Atomic rehearsal with live function/hook definitions and synthetic rows also passed.
The 53-case suite remains isolated; full E2E/provider/concurrency/DR claims are unchanged.

Database execution update 2026-11-17: [SQL alignment checks](../test-data/check-database-alignment.mjs)
passed 53 isolated PostgreSQL checks against V1–V5 and populated V1+V2 upgrade.
Maps parts of CFG/SRH (settings), IAR (role persistence), CTR (cash), REF/RSL/RAD
(refund/rights), RPS/REP (report sources/closing) and BTR (retention metadata/RLS).
Full suites below retain Not Run where their API/UI/provider/concurrency/operational
scope is untested. [Database guide](../../docs/database/README.md) records limits;
no live deployment, native multi-connection race or RPO/RTO result is inferred.

D10 backup/long-term retention target: [BTR-01–20](../test-cases/backup-and-long-term-retention.md)
maps SRS DI-03 and historical consistency NFR-07/08 to accepted
[ADR 0017](../../docs/adr/0017-backup-and-long-term-transaction-retention.md), 2026-11-17.
Includes two strict one-calendar-year inactivity clocks, active/unresolved exclusions,
verified complete external archive and indexed retrieval, weekly backups (8 weekly/
12 monthly), indefinite archive retention, RPO ≤7 days/RTO ≤24h and operator retrieval
within 24h. All Not Run; [runbook](../../docs/setup/backup-and-long-term-retention.md)
and G11 infrastructure/contracts/drills remain planned, with no live data transfer.

D09 settings/refund/history/routes target: [SRH-01–18](../test-cases/settings-refund-history-and-routes.md)
maps SRS ID-18/21/22, BM17/20/21, QD45/54–59, §5.1 and UC-16/17/18/23 to
[ADR 0016](../../docs/adr/0016-settings-refund-cutoff-history-and-routes.md), accepted
2026-11-17. Positive integers without business ceilings, 180-minute initial/legacy
refund policy, captured version, strict new-request cutoff, continuing old requests,
Showtime-start history boundary and child workspace routes are planned. All Not Run;
G1/G7/G8/G9 source code, migrations and executable tests remain pending.

Reporting recognition/closing target: [REP-01–20](../test-cases/reporting-recognition-and-closing.md)
maps SRS ID-23/BM22–23/QD60–68 and UC-24/25 to accepted D08
[ADR 0015](../../docs/adr/0015-reporting-recognition-and-closing.md), 2026-11-17.
Provider-date BM22, Showtime-month BM23 ticket net, VND, source/verification timing,
immutable close, open-source backdating versus next-open correction, and actual
admission popularity are planned. All Not Run; G10 implementation/automation pending.

Reporting/price-source target: [RPS-01–12](../test-cases/reporting-price-sources.md)
maps SRS ID-23/BM22–23/QD60–68, UC-24/25 and purchase/refund price consistency
to [ADR 0014](../../docs/adr/0014-reporting-scope-and-price-sources.md), accepted
2026-11-17. Admin external concession/cost sources, missing-versus-zero,
seat-only actual prices and source trace are planned; all cases Not Run.
G6/G8/G9/G10 code/UI/database/automation remain pending. D08 policy is separately
decided by ADR 0015 and covered by REP cases above, not by D07 cases alone.

Refund/admission target: [RAD-01–16](../test-cases/refund-admission-rights.md) maps
SRS ID-19/BM18/QD46–51, ID-21/BM20/QD54–57 and UC-17/18/26 to
[ADR 0013](../../docs/adr/0013-refund-admission-eligibility-and-counts.md), accepted
2026-11-17. Covers first-entry eligibility/races, continued pre-entry requests,
E=N-A-R-B, pending-zero versus USED/refunded, restoration/window and replay.
All Not Run; G7/G9 API/UI/database/automation remain pending. D09 cutoff/configuration/version is specified by ADR 0016 and SRH cases above. VAL fixtures without refunds keep R=B=0.

Refund-release target: [RSL-01–12](../test-cases/refund-seat-release.md) maps SRS
ID-21/BM20/QD55–57 and UC-18 to [ADR 0012](../../docs/adr/0012-refund-completion-seat-release.md),
accepted 2026-11-17. Covers approval plus verified-success release, retained
blocks/budget under uncertainty, safe unsuccessful closure, replay after resale
and recovery after local persistence failure. All Not Run; G9 remains pending,
and D06 is now specified by ADR 0013; D09 policy follows ADR 0016/SRH cases.

Identity self-service role target: [IAR-01–12](../test-cases/identity-role-boundaries.md)
maps SRS ID-05/BM05/QD13–14/UC-09 and ID-03/BM04/QD10–12/UC-07 to
[ADR 0011](../../docs/adr/0011-customer-profile-and-password-reset-roles.md),
accepted 2026-11-17. Customer-only profile editing and recovery replace the former
Admin/Staff editing and Admin reset exception. All IAR cases are Not Run; G2 must
align application/UI/executable tests. ACC-03/11/12 and ID-T22 specifications were
revised; old role-success test results cannot establish the new baseline.

Counter-sale delivery: [CTR-01 through CTR-16](../test-cases/counter-bookings.md)
maps ID-20 to [G8 verification](g8-counter-sales.md), including cash, verified
transfer, print/reprint and separate group admission.

Customer refund approval target: [REF-01–12](../test-cases/customer-refunds.md)
maps SRS ID-21/BM20/QD54–57 and UC-17/18 to the 2026-11-16 owner decision
[ADR 0009](../../docs/adr/0009-customer-refund-approval.md). These are planned cases,
all Not Run; G9 API/UI/database and automation are pending. D05 release behavior
is resolved by ADR 0012 and D06 admission behavior by ADR 0013; D09 policy assertions follow ADR 0016/SRH cases. System-required Payment
reversals are tested separately from Customer requests and Admin review.

Configurable Booking/Scheduling target: [CFG-01–16](../test-cases/booking-scheduling-settings.md)
maps SRS ID-22/BM21/QD58–59 and SRS ID-10/12/13/19 to the 2026-11-16 owner
decision [ADR 0008](../../docs/adr/0008-versioned-booking-scheduling-settings.md).
These are planned acceptance cases, all Not Run; G1 API/UI/database implementation
and its automation are pending. D09 positive integers without business ceilings and captured refund policy follow ADR 0016/SRH cases.

Admin Movie creation: [CAT-A01–12](../test-cases/admin-movies.md) maps CAT-01/ID-04
to `AdminMoviesTests`, `AdminMoviesSecurityTests`, the dedicated Movie creation
scenario in `IdentityIntegrationTests`, TestCafe `admin-movies.test.js` and
catalog/report cache invalidation in `check-admin-prefetch.mjs`.
CAT-A09–12 add `MoviePostersTests`, `SupabasePosterStorageTests`,
`AdminMoviePostersSecurityTests` and poster scenarios in `admin-movies.test.js`.

Admin account/Booking workspace: [management cases](../test-cases/admin-management.md)
maps the 2026-10-24 owner decision and ID-04 to `AdminAccountStatusTests`,
`AdminManagementSecurityTests`, `AdminBookingsTests`, the suspension scenario in
`IdentityIntegrationTests` and TestCafe `admin-dashboard.test.js`.
ADM-M09–11 map prefetch, cache ownership, background refresh and late-read protection
to `check-admin-prefetch.mjs` and the delayed-response/access-revocation TestCafe cases.

Map requirements to acceptance criteria, test cases, automated tests, and execution results here.

Admin dashboard: [ADM-01–10](../test-cases/admin-dashboard.md) maps ID-04 to
`AdminDashboardSecurityTests` and `AdminDashboardTests` for the overview API.
TestCafe also verifies Overview stays the default and User/Booking navigation
preserves the sidebar and browser document.
See [design and commands](../../docs/design/admin-dashboard.md).

Customer account: [ACC-01–14](../test-cases/customer-account.md) maps ID-02/04/05 and
TCK-01/02/03 to IdentityProfileTests, MyTicketsTests, TicketQrTokensTests,
IdentityIntegrationTests, `account.test.js` and `account-session.test.js`. See [design/run instructions](../../docs/design/customer-account.md).

Identity: [acceptance cases](../test-cases/identity.md) map ID-01/02/03/04 and
[ADR 0006](../../docs/adr/0006-google-verified-customer-identity.md) to
[backend integration tests](../../backend/src/test/java/com/se113/movie_ticket_ms/modules/identity/IdentityIntegrationTests.java)
and [TestCafe workflows](../e2e/testcafe/identity.test.js). Run instructions and
database isolation are in [Identity setup](../../docs/design/identity.md).

ID-T15 covers the Resend email boundary in
[Resend adapter tests](../../backend/src/test/java/com/se113/movie_ticket_ms/modules/identity/ResendIdentityMailTests.java).
ID-T13 also checks the `503 EMAIL_UNAVAILABLE` API response and rollback of a failed
resend without invalidating the previous challenge. ID-T16 exercises the default
frontend API path, restored header identity and Sign out through TestCafe.

ID-T17 maps ID-03 to the reset-email link assertion in the Resend adapter tests,
the existing one-time/session-revocation backend integration test and the TestCafe
reset-link workflow. ID-T18 covers Google registration and subsequent sign-in
using the default same-origin backend entry path without a frontend override.

ID-T19 maps the owner decision on 2026-10-19 to backend integration and TestCafe
coverage for Google Customers creating a first password using the reset email,
then signing in through both methods with the same Customer ID.

ID-T22 now maps the 2026-11-17 D04 Customer-only recovery decision. Existing
`IdentityPasswordResetTests` and the Admin variant of
`passwordResetIsOneTimeAndRevokesExistingSession` in `IdentityIntegrationTests`
still reflect the superseded 2026-10-25 permission and need G2 migration to
Admin/Staff denial, including old Admin tokens. Customer recovery and shared
Resend template coverage remain relevant; no new run result is claimed here.
# G1 execution update

[G1 settings mapping](g1-settings.md) records actual unit/security, PostgreSQL,
PGlite and TestCafe evidence, separating implemented settings seams from remaining
G4–G9 workflows. It supersedes specification-time Not Run labels only for the
explicitly executed scope.
