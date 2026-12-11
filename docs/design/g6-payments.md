# G6 electronic payments

Live schema update 2026-11-30: V6–V13 are installed on Supabase as bundle
20261130093955. See [deployment evidence](../database/supabase-deployment-2026-11-30.md).
This supersedes delivery-time rollout notes below; provider/application gates
remain separate from installed persistence.

Delivery scope 2026-11-30: the owner deferred PayPal and requested no SePay
localhost-webhook test. The application workflows/real checkout are delivered
with deterministic fake evidence and a separate credentialed SePay Test Mode
code-extraction smoke. See [delivery report](../reports/g6-implementation.md).
Provider E2E acceptance and live migration rollout retain their separate gates.

Payment owns provider adapters, Attempts, verified events, reversals and financial
facts. Booking owns allocation/confirmation; Tickets owns issuance. All local
confirmation writes join one transaction. Provider I/O happens after durable intent,
outside database transactions. No browser success flag confirms a purchase.

## Provider capabilities

Server configuration enables methods; no client provider/environment or FX input.
All methods are disabled until configured. Fake is loopback only and prohibited
under the prod profile. SePay is TEST only; PayPal is SANDBOX only. Live card is
outside scope. Keys and tokens are environment variables, never frontend values.

| Adapter | Create | Query | Cancel | Refund / query refund |
|---|---|---|---|---|
| Fake external fixture | Idempotent Attempt key | All outcomes | Supported | Supported |
| SePay Test Mode | Attempt-specific configured account/bank QR | Paginated authenticated v2 transactions | Unavailable | Unverified; manual reconciliation required |
| PayPal Sandbox | CAPTURE order, hosted approval | Order + capture; approved orders use stable capture key | Unavailable for this integration | Captured-payment refund / refund details |

Sources checked 2026-11-30: [SePay Test Mode](https://docs.sepay.vn/test-mode.html),
[authenticated transaction reconciliation](https://developer.sepay.vn/vi/sepay-webhooks/doi-soat-giao-dich),
[webhook fields](https://developer.sepay.vn/vi/sepay-webhooks/tich-hop-webhook),
[QR](https://developer.sepay.vn/vi/sepay-webhooks/tao-qr-va-form-thanh-toan),
[PayPal orders](https://developer.paypal.com/api/orders/v2),
[capture refunds](https://developer.paypal.com/api/payments/v2/captures-refund).
These references establish API shape, not credentialed Sandbox smoke success.
SePay query exhaustion/rate limits/transport errors remain UNKNOWN; absence of a
bank transfer is never represented as proof of successful provider cancellation.

Configure `payment.fake.enabled/url/secret`, `payment.sepay.enabled/account/bank/token`,
or `payment.paypal.enabled/client-id/secret/return-url/usd-per-vnd/quote-source/quote-time`.
PayPal uses a positive server-configured rate (at most 12 decimal places), source
and quote Instant; HALF_UP to two decimals. Booking VND stays separate. The
configuration is a test quote, not a market FX service. PayPal hosts payment detail
collection; the application accepts no card number, expiry or security code.

External smoke is Not Run until actual test credentials, SePay test bank account,
public HTTPS callback/return URL and PayPal account eligibility are supplied.

Update: SePay account/token and exact `MT` code recognition were verified in one
credentialed Test Mode simulation; see [scoped report](../reports/g6-sepay-code-smoke.md).
That result does not establish Booking/Ticket or webhook-delivery acceptance.

### SePay transfer code

New SePay Attempts use `MT` followed by exactly 25 uppercase base36 characters
encoding the complete unsigned 128-bit Attempt UUID, left-padded with zeros.
No UUID bits are discarded. Replaying Pay keeps the stored order reference;
a new retry Attempt gets a new code. Existing stored references are retained for
status queries, including the earlier hexadecimal format; never rewrite dispatched
payment identities to adopt the new format.

In SePay **Test Mode**, enable recognition and configure prefix `MT`, minimum and
maximum suffix length **25**, character type **letters and digits**, active.
The QR `des` uses that exact code. This fits SePay's documented maximum suffix
length of 30; the former 32-hex-character UUID suffix does not.
[Provider configuration](https://developer.sepay.vn/vi/sepay-webhooks/cau-hinh-ma-thanh-toan).

`tests/test-data/sepay-code-smoke.mjs` uses only the fixed Sandbox v2 host and
credentials loaded from the local environment/root `.env`. Default mode performs
read-only account preflight. `--simulate` creates one 10,000 VND simulated incoming
transaction using a Java-generated code sample. It persists an intent/idempotency
key before dispatch and reuses an existing result on restart. The request supplies
only transfer content, not the provider `code`, to verify automatic recognition.
Redacted evidence goes under ignored `artifacts/g6-sepay-smoke/`. This tests code
extraction; it does not establish Booking/Ticket or webhook-delivery acceptance.

## Attempts and dispatch

CUSTOMER + ownership + CSRF protect POST `/api/v1/bookings/{id}/payment-attempts`.
`Idempotency-Key` is a UUID; JSON contains only `method`. GET
`/api/v1/payment-methods` returns server-enabled methods. Owned GET
`/api/v1/bookings/{id}/payment-attempts/latest` recovers after reload/lost response.
Responses use no-store. Gate → Booking → Attempt → ordered seats is the write
lock order. A repeated key returns its original Attempt even when terminal;
another active Attempt wins over a concurrent new key. FAILED retry needs a new
key, same Booking, unexpired original deadline. No quote or hold is refreshed.

V12 adds dispatch-start and checkout evidence to existing Attempts. Immutable
references are filled once. The transaction commits identity/quote before a
conditional dispatch claim; only the claimant calls create, outside local locks.
Uncertain dispatch is not blindly recreated. Fake can query by Attempt identity;
SePay uses a deterministic transfer code. PayPal create-response loss without an
order ID requires provider investigation/recovery of that same order; do not start
a new Attempt or assume an expired provider idempotency window is still safe.

Install V12 only after inspecting/rehearsing an installed V11 database. Older
baselines need all missing subsequent migrations. V1–V11 remain untouched; no
live deployment is performed. `current_db.sql` is regenerated for empty DBs only.

## Verification and callbacks

Owned POST `/api/v1/bookings/{id}/payment-attempts/refresh` queries the configured
provider, outside the local transaction. Every result checks Attempt/Booking,
order/capture identity, immutable provider amount/currency, environment and known
state; SUCCESS additionally requires provider occurrence time and capture reference.
Rejected evidence is audited without changing purchase rights. Event identity
deduplicates verified results; the provider capture reference is globally unique
within provider/environment, preventing reuse for another purchase.

POST `/api/v1/payments/webhooks/{fake|sepay|paypal}` is the sole CSRF exemption.
Fake requires Bearer fixture secret; SePay requires configured `Apikey` secret;
PayPal sends transmission headers/body to its authenticated webhook verification
API (`payment.paypal.webhook-id`). Webhooks only trigger an authenticated status
query: browser/event payload amounts and success flags never become settlement
evidence. Separate Test Mode webhook secret/token/account scope SePay TEST.

## Successful capture and Ticket

One local transaction locks the purchase, verifies/deduplicates the provider event,
records the inactive SUCCESS Attempt and original-VND financial collection, confirms
Booking/all seats and inserts exactly one Ticket. Ticket issuance uses 32 random
bytes encoded base64url, SHA-256 hash, AES-256-GCM with random 12-byte nonce and
key-version AAD. Configure `tickets.qr-active-version` plus `tickets.qr-keys` JSON;
missing/invalid keys fail the transaction instead of issuing an unrecoverable QR.
On Render, set `TICKETS_QR_ACTIVE_VERSION` to a nonblank version already present
in `TICKET_QR_KEYS`. Set `TICKET_QR_KEYS` to a JSON object with standard Base64
values that decode to 32 bytes. For a new version, generate 32 random bytes and
add a new entry. Retain all existing entries and their exact values for old
tickets. Enter raw JSON in the Render environment field, with no outer shell quotes.
An HTTP 500 with `Ticket issuance key unavailable` means settlement reached
Ticket issuance and could not use the active key. Fix the environment and
redeploy. The reconciliation worker can retry the existing Attempt, or replay
the same SePay Test Mode webhook from its delivery log. Confirm Booking/Ticket
or the late-capture resolution before asking for any new payment.
The customer's payment refresh returns `503 PAYMENT_RECONCILIATION_PENDING`
for this configuration failure. Booking reads remain available. Ending an
unresolved payment's hold returns a conflict even after its deadline.
Recovery uses the existing authenticated My Tickets contract and never regenerates
the QR. Stored snapshots include captured screening, Movie, Cinema, Hall, seat
labels, Customer name, Booking ID, the original VND total and any purchased
concession lines. No admission
is consumed. A failure after capture evidence is obtained rolls back all local
writes; the next query commits that same external capture, without another charge.

The real checkout reads enabled methods/latest Attempt and submits only method
and request UUID. It persists both before dispatch and freezes the submitted
method during response uncertainty. Reload recovers server state or retries that
same command. Provider bank QR and hosted redirect come from stored checkout;
fake QR is clearly labelled as test-only. No raw card fields, concession inputs or
service fee appear in the real purchase. Failed requests can retry on the same
Booking/deadline; unknown status offers refresh/polling, confirmed purchase links
to its existing Ticket, and pending/completed reversals retain distinct messages.

## Non-success outcomes and reconciliation

FAILED becomes inactive and preserves the hold until its original deadline;
CANCELLED releases only that unpaid purchase, and cannot release seats while
another unresolved/captured Attempt exists. UNKNOWN stays protected and queried.
PENDING before deadline retains the hold. At timeout the workflow queries first,
then cancels only where the adapter supports it; verified cancellation releases.
Non-cancellable bank/hosted orders may release after a verified PENDING timeout,
remaining durable status-query work for late capture. No cancellation result is
fabricated and no refund is requested without verified capture. Transport errors
retain UNKNOWN and the original order/key. Stale non-success never downgrades a
capture or reactivates a terminal Attempt.

The reconciliation worker runs every 10 seconds after 15 seconds by default,
keyset-scanning 100 unresolved Attempts per sweep with wraparound. Each external
query is outside a local transaction; local application serializes by Booking.
Failures remain durable work for the next sweep/restart. Configure
`payment.reconciliation.enabled/interval-ms/initial-delay-ms` to operate it.

## Late capture and system reversal

An expired HELD purchase first releases its own allocation under the same locks;
fulfillment then requires every original physical seat AVAILABLE and the captured
screening revision still published/unchanged. Any other HELD or BOOKED seat fails
the whole acquisition. Confirmed purchases never change identity or lose their
Ticket due to a second Attempt's late capture; that extra capture gets its own
system reversal. A purchase already resolving/reversed is never fulfilled later.

Unfulfillable capture commits its verified collection and durable unique REFUND
intent, using REVERSAL_PENDING for an unconfirmed Booking. Dispatch claims that
intent once before provider I/O. UNKNOWN/PENDING queries the same refund reference
or (fake only) operation key; it never submits a new refund. SePay's unsupported
refund stays UNKNOWN with audit for operator/provider investigation; this does not
invent manual-completion authority. A PayPal lost create/refund response without
provider reference likewise needs recovery of the same operation, not a fresh key.
Verified refund completion records evidence/original-VND refund fact and marks an
unfulfilled purchase REVERSED atomically. V13 corrects full-system-refund VND
accounting to the original collection, avoiding inverse-FX rounding drift.
