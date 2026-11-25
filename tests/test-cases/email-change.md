# Customer email-change acceptance cases

Baseline: owner decision 2026-11-18, [ADR 0019](../../docs/adr/0019-email-change-verification-and-session-policy.md),
SRS ID-05/BM06/QD15/UC-10. G2 implementation and isolated execution are recorded
in [G2 traceability](../traceability/g2-identity.md); consult it for each executed
layer and remaining variants rather than treating every case/layer as Pass. Use isolated accounts/mail fixtures, server clock
and deterministic race synchronization. Never send to real customer addresses.

| Case | Scenario | Expected result | Verification |
|---|---|---|---|
| ECH-01 | Active verified Customer requests unused target email | Six-digit code sent to target only; purpose/principal/target-bound hash, expiry +10 min, five wrong attempts; old verified email remains active | API + DB + mail fixture + TestCafe |
| ECH-02 | Anonymous/Admin/Staff/suspended/unverified Customer, missing CSRF, forged principal | Deny without challenge/email/profile/ownership changes | Security integration |
| ECH-03 | Wrong code then fifth wrong attempt; expired code just before/equal/after deadline | Wrong attempts bounded and persisted; fifth exhausts; equality/after expiry rejects; no email replacement | Clock-controlled integration |
| ECH-04 | Resend at 59 seconds then at 60 seconds | First rejected, second issues fresh code/expiry/five-attempt allowance; old code invalid; old verified email remains active | API + clock + TestCafe |
| ECH-05 | Mail delivery/dispatch fails for request or resend | No sent-success claim; no replacement of active email; previous usable challenge not invalidated by failed resend | Fault-injection integration |
| ECH-06 | Confirm valid target code | One-time atomic replacement; Customer ID, Google provider subject/link, Bookings/Tickets unchanged | API + transactional DB |
| ECH-07 | Use registration/reset code, another Customer's challenge, altered target, or consumed code | Reject purpose/principal/target mismatch or reuse; no changes | Security + DB |
| ECH-08 | Two Customers verify same target concurrently, or target becomes occupied after request | Exactly one uniqueness commit; loser retains old email/identity; no partial challenge/profile/session success | Native concurrent DB |
| ECH-09 | Complete email change while two sessions and old reset tokens exist | Initiating session refreshed/preserved; other sessions revoked; old reset tokens cannot redeem; recovery uses new email | Security integration + TestCafe |
| ECH-10 | Google Customer changes email then signs in via existing Google subject | Same Customer identity/Bookings/Tickets; no implicit email-based provider merge or duplicate account | OIDC fixture + DB |
| ECH-11 | Retry identical request/confirm/resend after lost response; changed payload under same key | Original authenticated result; no second mail or second mutation; payload mismatch conflicts | Idempotency integration |
| ECH-12 | Concurrent resend/confirm, local failure before commit, inspect logs/responses | One coherent winning challenge/version; no partial replacement or plaintext code/reset/QR/credential logging | Fault/concurrency/security integration |
