# Let Admin provision Cinema Staff accounts

Accepted by the project owner on 2026-12-03. Admin can create a new
`CINEMA_STAFF` account in the Admin Users workspace under ID-04. This extends
the existing operator provisioning workflow for Staff.

The endpoint requires an active Admin session and CSRF. Identity fixes the new
role to `CINEMA_STAFF`, stores a BCrypt hash of the initial password and creates
the account as `ACTIVE` with no email verification claim. Email uniqueness
applies across all roles. Creating a duplicate email leaves the existing
account intact, including when two requests race. Management responses omit
credentials. The backend logs the provisioning Admin and created Staff IDs.

The Staff member signs in with email and password. An Admin uses the existing
Assign Cinema action to grant work within one Cinema. Customer registration,
Google sign-in, password recovery and operator provisioning of Admin accounts
retain their existing boundaries. The existing account schema supports the
operation.

The Admin Users workspace can also replace a Staff password under
[ADR 0023](0023-workspace-password-management.md).
