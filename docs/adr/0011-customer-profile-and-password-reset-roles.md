# Separate Customer profile editing from password recovery eligibility

Status: accepted by the project owner on 2026-11-17, resolving D04 in the [SRS alignment plan](../planning/srs-alignment-plan.md). Only Customer may self-edit their profile or use Forgot password. This is a documentation decision; application/UI/test alignment remains G2.

[ADR 0023](0023-workspace-password-management.md) adds authenticated dashboard
password operations for provisioned accounts. The Customer-only eligibility
specified here still governs profile editing and public recovery.

SRS ID-05/BM05/QD13–14 and UC-09 restrict self-service name/phone updates to the authenticated Customer's own account. This replaces the 2026-10-25 design that allowed Admin and Cinema Staff to edit their own profiles. The backend must reject Admin/Staff profile mutations even if they call the endpoint directly, and the UI must remove their Edit profile action and editable profile form. Hiding a menu alone does not enforce authorization.

Customer updates still trim/validate permitted fields, preserve the same identity, email, role, status, credentials, provider links and Booking/Ticket ownership, and refresh session identity after a valid save. Email change and password recovery remain separate workflows. Reading current session identity for role display/workspace navigation does not grant profile editing or access to Customer My Tickets.

The owner explicitly removed the 2026-10-25 Admin password-reset exception in favor of the Customer scope of SRS ID-03/BM04/QD10–12 and UC-07. Forgot password is available only to ACTIVE Customers with their current verified email, including Google Customers creating their first password. Admin and Cinema Staff are ineligible even when ACTIVE and verified. Check eligibility when requesting a reset and again when redeeming a token; an earlier Admin token cannot authorize a password change after this policy applies. No token/email is issued to an ineligible role. Existing generic request acknowledgement is not proof of eligibility or delivery; D04 does not require a new public error code for ineligible roles.

Eligible Customer resets retain the one-time 30-minute token, current-email binding, password policy/BCrypt, stable identity/provider links and old-session invalidation. This decision does not add an administrative password-provisioning/reset endpoint or authorize Admin/Staff to recover via a Customer identity. Role/verification/status checks must not be relaxed to enable recovery.

The current `IdentityService.updateProfile` allows CUSTOMER/ADMIN/CINEMA_STAFF, while `canResetPassword` allows CUSTOMER/ADMIN; frontend/profile/reset test sources still exercise the former permissions. G2 must change application/security/UI/tests together, including Admin reset-success fixtures and token redemption checks. Existing passing results for the former contract would not verify this new target. No application code, executable tests or database were changed by this ADR. See the planned [IAR-01–12 cases](../../tests/test-cases/identity-role-boundaries.md).
