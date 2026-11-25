# Customer verified email change

Implemented G2 under ADR 0019. Identity owns `EmailChanges`, `EmailChangeRepository`
and `EmailChangeController`. No cross-module repository access or provider relinking.

POST `/api/v1/identity/email-change` accepts `{newEmail}`, returns 201 with
`{challengeId,targetEmail,expiresAt,resendAvailableAt,remainingAttempts}`.
POST `/confirm` accepts `{challengeId,code}`, returns `{customerId,email,changedAt}`.
POST `/resend` accepts `{challengeId}`, returns a replacement challenge.
All require current Customer authentication, CSRF and a UUID `Idempotency-Key`.
Errors have code/message/requestId; responses are no-store. Expiry is strict at
600 seconds; resend is allowed from 60 seconds. The fifth wrong code exhausts
the challenge. Identical wrong-code retry does not spend another attempt.

The existing purpose-scoped `email_verifications` table stores EMAIL_CHANGE
challenges; BCrypt protects SHA-256 purpose/actor/target/code evidence. V7 adds
actor/key/operation/payload-fingerprint/result storage. Fingerprints also use
BCrypt over SHA-256 so six-digit confirmation payloads cannot be cheaply enumerated.
Authorized replay precedes fresh challenge/window checks; different payload conflicts.
The browser keeps an operation key for retry until the operation/input changes.

Transactions acquire normalized target-email advisory locks before locking the
Customer row, consistent with existing Google/registration/reset collision locks.
Confirm/resend re-read the owned purpose-bound challenge after locking. PostgreSQL
email uniqueness is the final guard. Two Customers targeting one address cannot
both commit. Issue/supersession/result writes roll back on dispatch failure; a
previous usable code survives failed resend. Mail is external: a local transaction
failure after dispatch can leave an unusable email, but cannot report committed success.

Only successful verification replaces the email. Customer ID, provider subject,
purchases and historical snapshots remain intact. Confirm captures the initiating session version while the account row is locked,
then refreshes that session; other sessions fail the existing account-version check on their
next request. Old reset tokens are revoked; future recovery uses the current email.
The UI reports failures, supports pasting a code, and refreshes header identity.

V7 must follow V6. Do not replay applied V1-V5, or run the generated empty target
against a populated database. V7 is not deployed live by this work. The trusted
backend database role requires access to the new RLS table; no browser policy or
Supabase Auth dependency is added. Run isolated native tests and TestCafe as in
[running tests](../setup/running-tests.md); [report](../reports/g2-implementation.md)
separates fixture verification from live Google/mail/proxy smoke checks.
