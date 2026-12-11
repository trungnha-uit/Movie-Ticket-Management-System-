# Confirm Customer refunds after a manual transfer

Accepted by the project owner on 2026-12-11. This supersedes Customer refund dispatch and provider confirmation in ADR 0012 and ADR 0021. Payment reconciliation reversals retain their provider workflow.

An Admin reviews a Customer-originated request. Approval reserves the same amount and admission rights until the Admin transfers the quoted amount outside the application and confirms completion with the original transfer reference and actual transfer time. The quote uses the verified capture currency and original purchase allocation, including any eligible concessions on the final refund. Reporting uses original VND and the actual transfer timestamp.

The Payment Reversal stores the transfer evidence and the confirming Admin. Transfer references are unique for manual refunds and an identical confirmation request can be replayed. Recording the reversal, audit, revoked admission rights, released seats and financial event succeeds or rolls back as one transaction. If saving fails after the transfer, retry confirmation using the original details.

Open requests with a legacy Payment Reversal retain their admission and financial reservations until the original operation is reconciled. Open approved requests without such a row can use the manual flow. Historical records and completed refunds keep their existing evidence.
