# G9 verification

| Cases | Evidence |
|---|---|
| REF-01 through REF-04 and SRH refund cutoff | Spring MVC and isolated PostgreSQL exercise original owner, overlapping seat selection, duplicate request and original amount. SQL exercises the captured cutoff after timing changes. Exact wall-clock equality was not separately forced. |
| REF-05, REF-06, REF-09 and RSL-01/02/08 | Two reviewers race for one decision. Approval does not release inventory. Rejection removes only its own block. TestCafe covers Customer submission, Admin approval and later processing. |
| REF-08/10/11 and RSL-03 through RSL-11 | Native fixture exercises uncertain provider responses, repeated operations, a forced local accounting failure, recovery with the same operation, and verified final failure. Isolated SQL checks replay after resale, rejection of insufficient evidence and additive foreign currency quotes. G6 system reversal regression passes independently. |
| RAD-01 through RAD-16 | Native concurrency exercises first check-in against a whole refund request. A previously valid partial request continues after unblocked entry. Refund completion preserves actual admission audit. Existing isolated SQL and G7/G8 browser cases regress no-refund and counter admission. |
| REF-12 | Account form shows the pending request and blocked rights. Admin displays verified completion. Native checks verify full-refund and retained-used Ticket distinctions with original purchase history. |

The backend suite passed 26 tests on isolated PostgreSQL. The schema suite
passed 71 checks, including an empty schema and a populated legacy upgrade.
Five TestCafe flows passed against Spring Boot and the authenticated fake
provider. The G9 flow recorded one completed request, one provider refund
and one accounting fact. Frontend lint/build and generated contract checks
passed.

Evidence is under `artifacts/g6-e2e/` and `artifacts/schema-validation/`.
The cases above map the layers exercised and do not claim that every planned
membership, exact timing or device scenario in each numbered range was run.
V16 was not deployed to Supabase. Actual PayPal Sandbox refund movement and
SePay provider resolution were not exercised.
