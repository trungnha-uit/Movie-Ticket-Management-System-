# G0 baseline and contract delivery — 2026-11-18

G0's three remaining design/preparation requirements were delivered separately:

| Requirement | Delivery | Commit |
|---|---|---|
| Ownership/public application contracts | [ADR 0018](../adr/0018-g0-application-contract-ownership.md), [interfaces/transactions](../design/g0-application-contracts.md), [SRS mapping](../../tests/traceability/g0-contract-mapping.md) | `73f6503` |
| New endpoint OpenAPI | [50-operation design](../api/g0-openapi.json), [HTTP conventions/gates](../design/g0-http-contracts.md), approved BM22 filter and [email-change policy](../adr/0019-email-change-verification-and-session-policy.md) | `7d4e049` |
| Actual DB baseline / migration and recovery preparation | [Read-only inspection, migration protocol and isolated rehearsal](../database/g0-migration-readiness.md) | Commit containing this report; see Git log |

The first two G0 checklist items already recorded SRS 2.0 / Use Case 2.0 and
accepted D01–D10. They were reviewed, not reimplemented as application features.
The pre-existing uncommitted plan correction “after V2” → “after V5” is preserved
in the database/preparation commit, consistent with the installed bundled migration.

Owner clarifications obtained during G0:

- BM22 method filters: CASH / BANK_TRANSFER / CARD / ALL, with actual-source
  exclusions unchanged. No live card processing authorization.
- Email change: six digits, ten minutes, five wrong attempts, sixty-second resend;
  old verified email until atomic success; refresh initiating session, revoke other
  sessions and old reset tokens. ADR 0019 and ECH-01–12 record this G2 target.

Verification actually performed:

- OpenAPI generation/reproducibility, internal references, unique operation IDs,
  `/api/v1/` paths, owner/requirement/case links and mutation CSRF checks: PASS.
- Independent Swagger Parser `12.1.0` OpenAPI schema validation: PASS. Installed
  only under ignored `artifacts/openapi-validation`, no application dependency change.
- Isolated PostgreSQL alignment: 53 PASS; recovery/backfill/rollback rehearsal:
  6 PASS; generated schema check: PASS. Details/limits in the database report.
- Supabase migration-history/metadata reads: PostgreSQL 17.6, bundled migration
  20261117152331, 42 tables/RLS, current settings and original function signatures
  verified. No live DDL, application data mutation, backup restore or provider call.
- `git diff --check`: PASS. Application build and TestCafe were not rerun because
  no application behavior changed. Existing acceptance suites retain Not Run for
  their pending API/UI/provider/concurrency scope.

Remaining dependency gates: G6/G9 provider adapter authentication, acknowledgement,
query/cancel/refund capabilities and durable dispatch/reconciliation; G11 concrete
operator/storage/schedule/key recovery, native restore and measured RPO/RTO. OpenAPI
marks these gates rather than pretending the corresponding operations are deployed.
G3–G6 also need their dedicated detailed case families as identified in traceability.
All G1–G11 implementation checkboxes remain open. G0 completion means baseline,
interfaces and preparation are available; it does not establish system SRS acceptance.
