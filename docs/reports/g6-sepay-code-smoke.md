# SePay Test Mode transfer-code smoke — 2026-11-30

Scope: G6-14 / SRS ID-15/16, QD36–42. The owner supplied Test Mode
configuration and requested one simulated transaction to check `MT` + 25 symbols.
No application database migration, live transfer or Booking mutation was performed.

## Change

`SePayTestProvider.code` now encodes the complete unsigned Attempt UUID in
uppercase base36, left-padding to 25 characters after `MT`. No truncation or
independent random identifier is introduced. The QR uses the same reference.
Queries preserve an already stored order reference, including legacy hex codes.

The credentialed runner fixes the remote host to SePay Sandbox, validates that
the configured account/bank exist there, saves an intent/key before creation and
reuses that transaction when rerun. It never logs the token, webhook secret,
account number or account-holder name. The request omits `code` and passes only
`overrides.content`, exercising provider-side content recognition.

Provider references: [code configuration](https://developer.sepay.vn/vi/sepay-webhooks/cau-hinh-ma-thanh-toan),
[simulation workflow](https://developer.sepay.vn/vi/tien-ich-khac/test-mode/mo-phong-giao-dich),
[official CLI simulation request](https://github.com/sepayvn/sepay-cli/blob/main/pkg/cmd/sandbox/sandbox.go).

## Actual verification

| Check | Result |
|---|---|
| `PaymentProvidersTests` | PASS: 2 tests, no failure/error/skip; Maven build success |
| UUID encoding | PASS: zero UUID, maximum UUID and 100 random UUIDs; exact length/alphabet, reversible full UUID and matching QR reference |
| Authenticated Sandbox preflight | PASS: configured account matched, bank MBBank |
| Incoming simulation | PASS: one transaction, 10,000 VND, no real funds |
| Extracted provider code | PASS: exact match, not supplied as a pre-recognized `code` |

Java-generated Attempt UUID: `80c0679e-dfa5-47a4-8aed-c629b838787b`.

Transfer content: `Thanh toan ve MT7MEMXQZQFD3G0UT0JMRJDJKOR`.

Expected and recognized code: **`MT7MEMXQZQFD3G0UT0JMRJDJKOR`**.
Total length **27**; suffix **25**.

SePay transaction ID: `b8af4382-ec97-11f1-8895-0afffe87053b`.
Verified at `2026-11-30T08:26:21.990Z` / 15:26:21 Vietnam time.

Ignored evidence: `artifacts/g6-sepay-smoke/{preflight,code-sample,intent,created,result}.json`
and `artifacts/g6-sepay-smoke-unit.log`.

Reproduce unit sample from `backend` with JDK 21:

```powershell
.\mvnw.cmd -B -ntp '-Dtest=PaymentProvidersTests' '-Dsepay.code.sample=../artifacts/g6-sepay-smoke/code-sample.json' test
```

From repository root, `node tests/test-data/sepay-code-smoke.mjs` only checks
Sandbox account configuration. `--simulate` performs creation only if the saved
intent/result does not already identify this test transaction; reruns query the
same transaction instead of creating another one.

## Limits

This proves automatic transfer-code extraction and credentialed Sandbox create/read.
The synthetic Attempt is not an application purchase, so this run does not prove
webhook delivery/authentication, Booking confirmation, Ticket issuance or refund.
The remaining G6 browser/Sandbox acceptance work retains its own status; this
scoped result does not mark all of G6 or PayPal Sandbox complete.
