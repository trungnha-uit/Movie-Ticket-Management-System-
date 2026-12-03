# G10 reporting verification

Execution on 2026-12-03. The change covers ID-23, BM22/BM23, QD60–68 and
UC-24/25. The [runtime contract](../../docs/design/g10-reporting.md) describes
the report scopes, input revisions, close locks and versioned export.

| Cases | Evidence exercised |
| --- | --- |
| RPS-01, RPS-02, RPS-04/05, RPS-09/10, REP-09/10/11/13/15 | Native PostgreSQL 17.12 and Spring MockMvc on the isolated `g10_tests` database. Admin role and CSRF gates, versioned input replay, explicit zero and missing data, negative profit, conflicting database writer, stable closed snapshot and account-scoped Excel. |
| REP-01/02/05/20 | Native HTTP checks use a synthetic verified LIVE bank-transfer fact at Vietnam midnight. The test compares the two day filters, one-Cinema scope, gross, count, average and exclusion by CASH/CARD filters. |
| RPS-03/05/08/11, REP-01/03/04/06/07/09/12–14/17–19 | The isolated SQL suite exercises the V17 schema with synthetic verified cash, bank, Sandbox card, fake payments, partial refund and check-in fixtures. It checks allocation, input completeness, immutable closing, next-open posting and attendance projection. |
| RPS-12, REP-15/20 | `ReportWorkbookTests` opens the XLSX with POI and checks its cutoff, amount and the formula-like source reference stored as text. Native HTTP exports the held version after later input changes. |
| RPS-04/05, REP-04/20 | TestCafe exercises two mocked Reports views, including a refund-only narrow layout at 375 px, applied method and source trace, versioned export URL and disabled close for incomplete profit. Fifteen Admin workspace regressions also pass. |
| REP-19 | SQL verifies actual accepted admissions from online and counter fixtures, plus replay and test exclusion. `AdminDashboardTests` checks the Tickets contract and historical Movie display in the overview composition. |

The Maven selection ran 36 tests with no failures or skips, including G6–G9
native regression exercised by the shared integration class. TestCafe ran
17 tests with no failures. The isolated SQL suite passed 75 checks. Frontend lint and build passed.

The synthetic data is isolated. The case table lists exercised assertions,
including partial coverage of broader RPS/REP specifications. Provider-backed
acceptance and actual production financial reconciliation are still pending.
V17 has not been applied to live Supabase. Production also needs the first
Cinema opening date and its source reference.
