# Manage provisioned passwords within the authorized workspace

The project owner requested two dashboard operations on 2026-12-04.
Active Admin and Cinema Staff can change their own password with their current
password. Active Admin can set a replacement password for an existing Cinema
Staff account from Users. Staff can receive that replacement privately without
having to remember the previous password or having a verified email.

Both operations require an authenticated eligible role and CSRF and use the
existing password policy and BCrypt. Self-change verifies the current password
while holding the account lock and refreshes only the initiating session after
the update. An Admin reset expires existing sessions of the target Staff member
and records the Admin and Staff IDs. Resetting a Staff password preserves the
account's role, status, email and Cinema assignment. An account that is suspended
continues to be ineligible for sign-in.

These operations extend [ADR 0011](0011-customer-profile-and-password-reset-roles.md)
and [ADR 0022](0022-admin-staff-provisioning.md). The Customer-only Forgot password
flow, token redemption and profile-editing boundaries still apply. The workspace
operations issue no email or recovery token and use the existing Identity schema.
