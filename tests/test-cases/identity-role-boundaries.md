# Customer self-service role boundary acceptance cases

2026-11-19 reset/verification execution update: see the
[role-boundary report](../../docs/reports/identity-role-boundaries-2026-11-19.md).
IAR-07/08 now have service regression coverage and isolated HTTP/DB checks; this
does not mark profile-editing/email-change scenarios as implemented or passed.

Baseline: owner decision 2026-11-17, [ADR 0011](../../docs/adr/0011-customer-profile-and-password-reset-roles.md), SRS ID-05/BM05/QD13–14/UC-09 and ID-03/BM04/QD10–12/UC-07. D04 restricts both profile editing and Forgot password to Customer, replacing all-role profile editing and the 2026-10-25 Admin recovery exception. Current G2 implementation/execution is recorded by layer in [G2 traceability](../traceability/g2-identity.md); the original case specifications below remain stable. Do not infer every variant passed from a case-family mapping.

Use an isolated database, local email/OIDC fixtures and a controlled clock. Prepare ACTIVE verified Customer/Admin/Staff, suspended/unverified Customers, a Google Customer without password, and a reset token issued to an Admin under the previous policy. Never send actual recovery email or modify provisioned production accounts.

| Case | Scenario | Expected result | Planned verification |
|---|---|---|---|
| IAR-01 | An active authenticated Customer saves valid trimmed name/optional phone. | Own fields persist on the same ID; session identity reflects the save; verified email, role/status, password, provider links and Booking/Ticket ownership are unchanged. | Unit + DB integration + TestCafe |
| IAR-02 | ACTIVE Admin and Staff directly POST profile updates using valid sessions and CSRF. | Server denies the mutations with no writes. A trusted UI or verified email does not authorize profile editing for these roles. | Security + DB integration |
| IAR-03 | Admin/Staff opens the account menu and navigates directly to the account page. | No Edit profile action, editable profile form or Customer ticket content/request. Existing role/session display and authorized workspace access remain usable. | TestCafe |
| IAR-04 | Customer spoofs another account ID, role/status/email/password or submits invalid fields; anonymous/suspended caller or missing-CSRF request attempts a profile save. | No unauthorized account/field write. Server derives identity/eligibility from authentication; invalid mutations fail without partial updates. | Security + DB integration |
| IAR-05 | An ACTIVE verified Customer requests recovery and redeems a valid token. | Email goes to current verified email; token is hashed, one-time and expires after 30 minutes. Same identity/role retained, new BCrypt password works and old sessions are invalidated. | Unit + DB integration + TestCafe |
| IAR-06 | An ACTIVE Google Customer without password completes recovery, then uses Google and password login. | First password is added to the same Customer with Google link and purchases preserved; both sign-in methods work; no new account. | OIDC/email fixture + DB integration |
| IAR-07 | ACTIVE verified Admin or Staff requests Forgot password. | No reset token is created and no reset email is sent; account/password/sessions are unchanged. Generic request acknowledgement is not evidence of eligibility; no new response code is mandated by D04. | Unit + API + DB integration |
| IAR-08 | Redeem an unexpired, unused token previously issued to an Admin under the former policy; exercise a Staff token fixture. | Current role eligibility rejects redemption; password/session/account identity is unchanged. Token possession does not bypass the role check. | Unit + DB integration |
| IAR-09 | A Customer token is issued, then the account becomes ineligible before redemption. | Redemption rechecks current role/status/verified email; it cannot change password on an account now ineligible. Test setup changes eligibility through trusted fixtures, not a new product role-change endpoint. | Unit + DB integration |
| IAR-10 | Customer token is expired, consumed, unknown or bound to an email that is no longer current. Open a valid link without submitting it. | Invalid redemption fails without password change; simply opening a valid link does not consume it. Repeated successful redemption cannot reset twice. | Clock-controlled DB integration + TestCafe |
| IAR-11 | Request reset for a missing account, non-ACTIVE account or unverified Customer. | Preserve established behavior: missing account reports ACCOUNT_NOT_FOUND; non-ACTIVE reports ACCOUNT_UNAVAILABLE; no token/mail for ineligible cases. Do not activate/verify/promote the account to make recovery work. | Unit + API + DB integration |
| IAR-12 | Remove Admin/Staff edit actions while exercising pending/error session lookups, menu dismissal, logout, Admin navigation and Customer profile navigation on mobile. | No role/identity regression or unauthorized profile write; Customer editing still works. Existing Staff dashboard availability follows G8, not a new D04 entitlement. | TestCafe |

Migration of existing executable coverage in G2: restrict successful profile writes in `IdentityProfileTests` and `IdentityIntegrationTests` to Customer, add denied Admin/Staff writes, replace Admin/Staff edit-success scenarios in `account.test.js`, and replace Admin reset-success expectations in `IdentityPasswordResetTests`/integration with request/redemption denial. Keep Customer password/Google recovery and session/menu regression coverage. Update traceability/run results for the new baseline rather than reusing earlier Pass evidence.

## Workspace passwords

| Case | Scenario | Expected result |
|---|---|---|
| IAR-13 | Admin or Staff opens Change password in the dashboard and tries an incorrect current password, then submits the correct one. | No write on failure. Success changes the BCrypt credential, preserves identity and status, refreshes the initiating session and expires other sessions. The old password stops working. |
| IAR-14 | Send a self-change without CSRF/as Customer/anonymous. Race two valid changes using the same old password from separate sessions. | Unauthorized calls are denied. Exactly one concurrent change succeeds. |
| IAR-15 | Admin resets a Staff password from Users. Try the operation as Staff and target a Customer or Admin as Admin. Repeat for a suspended Staff member. | Only a Staff target is eligible for Admin reset. Existing target sessions expire and a suspended account stays suspended. Customer recovery never sends mail for these workspace operations. |
