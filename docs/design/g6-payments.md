# G6 electronic payments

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
