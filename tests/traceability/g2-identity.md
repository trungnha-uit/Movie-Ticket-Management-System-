# G2 Identity regression evidence

Execution: 2026-11-25, G2.8 on top of `5103651` (G2.7). Final commit is identified
by `git log --grep=G2.8`; generated logs/screenshots remain under ignored `artifacts/`.
Requirements: SRS ID-01-05, BM01-06, QD01-15, UC01-10; ADR 0006/0011/0019.

| Scope | Executable evidence | Result |
|---|---|---|
| Registration, verification, OIDC validation, session/CSRF, recovery | `IdentityIntegrationTests` | 38 Pass, native PostgreSQL `identity_tests` |
| Email-change authorization, ownership, mail/DB rollback, replay, uniqueness race, session/reset revocation, purchase preservation | `EmailChangesIntegrationTests` | 19 Pass, native PostgreSQL `g2_tests`, full V1-V7 |
| Email-change expiry at 599/600/601 seconds, resend at 59/60/61, role checks | `EmailChangesTests` | 8 Pass, controlled server clock |
| Customer-only recovery; strict Customer token expiry at 1799/1800/1801 seconds | `IdentityPasswordResetTests` | 22 Pass, including three added G2.8 boundary cases |
| Profile permission/validation | `IdentityProfileTests` | 8 Pass |
| Google role guards and Customer-only return paths | `IdentityGoogleRoleTests`, `GoogleReturnNavigationTests` | 8 + 8 Pass |
| Provisioned registration challenge rejection | `IdentityVerificationRoleTests` | 4 Pass |
| Mail adapter behavior | `ResendIdentityMailTests` | 15 Pass, loopback HTTP fixture |
| Account profile, role menus, mobile, session recovery, Google result presentation | `account.test.js`, `account-session.test.js` | 12 Pass, mocked HTTP |
| Email-change dispatch/code/expiry/resend error presentation and operation-key/CSRF retry | `email-change.test.js` | 2 Pass, mocked HTTP |
| Registration/recovery, Profile Google link/email change, callback failures, provisioned login/denied Customer actions | `identity.test.js` | 13 Pass, real backend + local OIDC/mail fixtures |

The main Maven run passed 127 tests. A focused rerun passed all 22 password-reset
tests after adding the three boundary cases: **130 distinct backend checks** across
the final class results. Counts do not add the 19 repeated reset tests twice.
The two browser layers passed 14 mocked + 13 real-backend checks (27 total).
Environment, earlier harness failures and results are recorded in the [delivery report](../../docs/reports/g2-implementation.md).

## Acceptance mapping and limits

| Cases | Evidence and executed scope |
|---|---|
| ACC-01-04, ACC-10-14; IAR-01-03/12 | Customer profile success, Admin/Staff denial/no editable form or tickets, CSRF, session refresh, menu dismissal and pending/error/mobile regressions |
| IAR-04 | Unit invalid-field/suspended denial, HTTP anonymous/CSRF and provisioned-role denial. Exhaustive forged-field combinations are not separately executed. Principal-derived update fields remain the server contract. |
| IAR-05-08/10-11; ID-T12/17/19/22 | Current verified email, hashed one-time token, strict 30-minute boundary, BCrypt, Google first password, old-session invalidation; full-schema provisioned-role request/redemption denial and revoked token rejection |
| IAR-09 | Trusted role-change fixtures reject previously issued Customer tokens for Admin/Staff; every possible status transition is not a separate native test |
| ECH-01/03/04 | Purpose/actor/target-bound evidence, old email retained, wrong-attempt persistence/exhaustion, strict expiry and resend boundary; unit clock boundaries plus native success/failure tests |
| ECH-02/07 | Active verified Customer scope, CSRF/session/key checks, registration-challenge substitution, foreign ownership, consumption and provisioned-role HTTP denial. Reset-table UUID substitution and every unknown-field combination are not separate cases. |
| ECH-05/06/09/10 | Request/resend dispatch rollback, atomic replacement, unchanged purchased Booking/Ticket/seat snapshots and Google subject, initiating session refresh/other-session rejection, old reset revocation/current-email recovery |
| ECH-08 | Two native concurrent Customers target one email: exactly one commit, loser keeps old identity/email; no partial consumption |
| ECH-11 | Durable request/confirm/resend replay, changed-payload conflict, wrong-code retry consumes one allowance, concurrent identical request sends one mail; UI retries retain UUID operation key |
| ECH-12 | Native resend/confirm race leaves one coherent winning version; injected completion-write failure rolls back email, consumption and reset revocation; stored hash/result assertions exclude plaintext code. Exhaustive deployment/log-sink audit is Not Run. |

The browser provider is an OIDC/mail fixture. Live Google consent, actual email
delivery, deployed proxy/HTTPS cookies and V6/V7 rollout are **Not Run** here.
ACC-06/07 refund-aware admission/history work stays G7/G9. This report does not
declare all variants/layers of every IAR/ECH case passed or complete the whole SRS.

## Dashboard password management, 2026-12-04

IAR-13–15 passed four Spring MVC/PostgreSQL checks on the dedicated loopback
`identity_tests` database. They cover both self-change roles, wrong and missing
current password, rejection above 72 UTF-8 bytes, CSRF, unauthorized or wrong-role targets,
concurrent use of the same old password, session expiry, and a suspended
Staff reset. The focused Maven run passed 41 checks including Customer reset,
profile and Admin authorization regressions.

Chrome TestCafe exercised mobile Staff self-change with mismatch and wrong
current-password feedback, plus the Staff-only reset action in Admin Users.
The Staff, Admin and account suites passed 31 checks with mocked HTTP responses.
Frontend lint and build passed.

The broader Identity run reported 78 passes and one error in the existing
Admin suspension case. That case opens the Booking list, which queries
`buyer_name`, a column absent from the V1/V2 Identity fixture.
No production account or database was used.
