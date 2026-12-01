# G6 traceability

| Requirement | Cases | Automation |
|---|---|---|
| ID-15 / BM15 / QD36–38 / PAY-01 | G6-01–05 | PaymentProvidersTests, G6IntegrationTests |
| ID-16 / BM16 / QD39–42 / PAY-02 | G6-06–11 | G6IntegrationTests |
| ID-17 / BM17 / QD43–44 / TCK-01 | G6-07/08/12 | G6IntegrationTests, browser suite |
| NFR-01/03/06/07; ADR0014 seat price | G6-02/03/06–12 | Native transaction/API/concurrency + TestCafe |
| Provider capability evidence | G6-13 | SePay code/create/read smoke passed; full provider E2E not run. PayPal deferred by owner |
| SePay Attempt reference / automatic code extraction | G6-14 | PaymentProvidersTests + sepay-code-smoke.mjs; scoped evidence separate from complete payment acceptance |
| Recovery after missing Ticket QR key | G6-15 | G6IntegrationTests with authenticated fake webhook, matching provider evidence and native PostgreSQL |

Runner: `node tests/test-data/run-g6-checks.mjs`. Results/evidence under
ignored `artifacts/g6-e2e/`; browser runner `node tests/test-data/run-g6-e2e.mjs`.
See [delivery report](../../docs/reports/g6-implementation.md) for actual results and limits.
