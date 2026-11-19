# Identity role boundary correction — 2026-11-19

Owner clarification: Admin and Cinema Staff cannot use Customer password recovery,
registration email verification or Google identity. Sources: business rules section
2, ADR 0006/0011, G2, IAR-05–11. Identity is the affected module; no schema or actor
provisioning policy changes.

Reset/verification correction:

- `permitAll` permits pre-login transport, not eligibility of every account. CSRF
  remains enabled. Exact POST paths replace the broad email-verification wildcard;
  CSRF/login remain usable by provisioned roles.
- Recovery requires current ACTIVE verified Customer at both request and redemption.
  Admin/Staff receive no token/email, and an earlier token cannot change their
  password or sessions. Generic acknowledgement remains permitted by ADR 0011.
- Registration challenge confirm/resend requires Customer and the bound current
  email, with existing pending status/expiry/attempt rules. Provisioned roles are
  never activated through public registration challenges.
- Regression tests first reproduced three Admin reset failures and two verification
  role failures, then passed after the service guards were corrected.

Scope limitation: this is the reported role-boundary correction, not completion of
all G2 profile-editing, email-change or UI work. No live migration or real mail was
sent. Test data and provider fixtures are isolated from the deployed database.

Google correction:

- Existing provider links and explicit link requests require Customer. Matching an
  Admin/Staff email now returns `ACCOUNT_UNAVAILABLE`, not an invitation to link.
  No account/link/session is created for those roles.
- Google return validation accepts Customer destinations only; `/admin/settings`
  is no longer an OAuth return target. The frontend password-login allowlist still
  preserves that canonical Admin route.
- Six Google role regressions cover both provisioned roles, stale links, explicit
  linking and matching emails. The two email-collision cases failed before the fix
  and passed afterward. Eight return-path tests preserve Customer navigation and
  reject workspace/unsafe destinations.

Verification: 19 password reset + 2 verification-role + 6 Google-role + 8 return-path
unit cases and 38 `IdentityIntegrationTests` passed (73 total, no skips). The real
HTTP/DB suite includes new Admin/Staff reset request and old-token rejection cases,
Customer first-password/one-time reset/session revocation and local OIDC fixtures.
`AdminManagementSecurityTests` and `BookingSettingsSecurityTests` also passed after
the exact-method/path allowlist change. Browser E2E for these changes was not run.

The first integration attempt failed before execution because the older test
PostgreSQL container did not recognize the machine's `Asia/Saigon` alias. Running
the test JVM with `-Duser.timezone=UTC` resolved that environment issue; application
timezone/business-time rules were not changed. Reproduce inside `backend` with
the documented isolated `TEST_DB_*` environment:

```powershell
.\mvnw.cmd '-Duser.timezone=UTC' '-Dtest=IdentityIntegrationTests,IdentityPasswordResetTests,IdentityVerificationRoleTests,IdentityGoogleRoleTests,GoogleReturnNavigationTests' test
```

Evidence: ignored `artifacts/identity-role-boundaries/` (copied Surefire summaries).
The G2 checklist records partial delivery and remaining UI/E2E/profile/email work.
