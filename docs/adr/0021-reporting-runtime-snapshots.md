# Serialize report closing with changes to source evidence

Status: implementation decision for G10. The recognition and period policy
continues to follow ADR 0014 and ADR 0015.

Continue to store one immutable snapshot per report kind, Cinema and month.
All-Cinema reads combine those same scopes and identify the component snapshots.
The close function takes short, non-waiting PostgreSQL SHARE locks over the tables
that can change the eligibility check or source set, then obtains the report-kind
advisory lock. A concurrent writer yields a retryable close conflict. With the
locks held, an eligible close saves its cutoff and manifest in the same
transaction as the period transition. Evidence committed after closing uses
the existing next-open-period allocation rule.

V17 preserves existing financial events and snapshots. New financial facts
take their Cinema and Showtime basis from the Booking's captured screening
revision. A pending test operation does not block an actual-report close.
