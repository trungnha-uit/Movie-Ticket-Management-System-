# G2 Identity delivery - 2026-11-25

## Requirement 1: Customer profile boundary

IdentityService rejects Admin/Staff writes; account menus omit Edit profile and direct
navigation renders account identity without an editable form or Customer tickets.
IdentityProfileTests: 8 passed. Frontend lint passed. Updated HTTP/DB and TestCafe
assertions replace the obsolete provisioned-role profile success expectations.
Native DB verification requires the isolated PostgreSQL service; Docker was unavailable
at the initial check. Browser execution results will be recorded below.

## Requirement 2: Explicit Google link from Profile

Customer Profile starts the existing state/session-bound Google link flow. Success
returns to Profile with confirmation; authenticated callback failure returns with
safe error codes for mismatch, occupied subject and cancelled/expired flow. No
email-based merge is introduced. TestCafe assertions cover result presentation;
real Google consent remains a separate deployment smoke test.

## Requirement 3: Google Customer role boundary

Existing backend guards reject provisioned-role email collisions, new links and
legacy provider links. Added explicit-link replay coverage for legacy Admin/Staff
subjects and browser assertions that neither role has a Google action. Retained
password workspace and Customer provider-subject identity regressions.

## Requirement 4: Registration verification target authorization

Existing POST-only public allowlist remains limited to registration confirm/resend;
email change stays authenticated. Extended service coverage to both ACTIVE and
PENDING_VERIFICATION provisioned-role challenges: neither resend nor confirmation
sends mail or activates an account. Public routing never replaces target-role checks.

## Requirement 5: Request/confirm/resend verified email change

Implemented the three G0 HTTP operations, active verified Customer guards, CSRF,
UUID idempotency keys, purpose/principal/target-bound hashes, 10-minute strict
expiry, five wrong attempts and inclusive 60-second resend. Failed dispatch
preserves the previous challenge. V7 stores durable actor/operation retry results
with hashed payloads; identical wrong-code retries do not spend another attempt.

Native `EmailChangesIntegrationTests`: initial 13 cases passed on PostgreSQL 17.11,
separate `g2_tests`, including concurrent uniqueness and local failure rollback.
`EmailChangesTests`: 8 clock/role cases passed. Schema regression: 57 passed;
generated V1-V7 target creates 43 tables. Frontend lint/build passed. Final
HTTP/browser reruns and remaining limits are recorded at the end of this report.

Full-schema testing exposed reset-token creation-time drift against the V3 30-minute
guard. Repository insertion now captures created/expiry from the same server instant;
replacement revokes old tokens and redemption ignores revoked tokens.

## Requirement 6: Identity continuity and session policy

Confirmation now captures the initiating session's account version inside the same
locked transaction as email replacement. A later password reset/status update
therefore cannot be accidentally adopted while refreshing that session. The UI
reloads authoritative profile identity after confirmation, including successful
replay, instead of assuming an earlier retry result is still the current email.

Added a native purchased-Booking/Ticket fixture assertion: IDs, ownership, seat
purchase and historical ticket/QR snapshots remain byte-for-byte equivalent
across email verification. Existing HTTP coverage checks the old email before
confirmation, refreshed initiating session, rejected other session and old reset
link, and unchanged Google-subject identity after the change.

## Requirement 7: Customer-only password recovery

Retained existing Customer-only `canResetPassword` checks at request/redemption.
Added full V1-V7 HTTP/DB regressions for Admin/Staff requests and earlier Customer
tokens after trusted fixture role changes: no new mail/token/password/account/session
mutation. Added replacement-token revocation, exact 30-minute timestamp, one-time
redemption, BCrypt and old-session denial against current constraints. The prior
G2.5 persistence fix makes these flows compatible with the installed V3 guard.
