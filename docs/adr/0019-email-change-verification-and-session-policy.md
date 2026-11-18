# Verify the new email before replacing a Customer's current email

Status: accepted by the project owner on 2026-11-18 during G0, for SRS
ID-05/BM06/QD15/UC-10. G2 implementation remains pending. This supplements
[ADR 0006](0006-google-verified-customer-identity.md) without changing Google
provider-subject identity or Customer ownership.

Only an authenticated active verified Customer may request a new unique email.
Send a six-digit numeric code to the new email, valid for ten minutes, with at
most five wrong attempts. Resend is available after sixty seconds, issuing a new
code/ten-minute expiry/five-attempt allowance and superseding the old code. Until
verification commits successfully, the old verified email remains active.
Persist hashed, purpose/Customer/target-bound evidence; one-time consumption and
uniqueness must be rechecked atomically. Dispatch failure must not claim success
or invalidate a previously usable challenge. Ordinary expiry rejects at its
deadline; request/retry uses server time.

After successful change, preserve Customer ID, Google link, Bookings and Tickets,
refresh the current session with the new email, revoke other sessions and invalidate
old password-reset tokens. This chooses continuity for the initiating session while
preventing other sessions and reset links from retaining stale email authority.
Do not merge or relink provider identities by email. New recovery uses only the
new current verified email. See [ECH cases](../../tests/test-cases/email-change.md)
and [HTTP contract](../design/g0-http-contracts.md); none are executed by this ADR.
