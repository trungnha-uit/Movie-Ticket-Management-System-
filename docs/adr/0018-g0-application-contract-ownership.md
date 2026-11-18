# Keep workflow composition in Booking and source facts with their owners

Status: implementation design for G0, 2026-11-18, within the approved modular
monolith and D01–D10. This records module placement, not a new business policy
or delivery of G1–G11. See [contracts](../design/g0-application-contracts.md).

Booking hosts settings administration, Customer refund orchestration, counter-sale
orchestration and reporting composition as separate application interfaces. This
follows the database guide's existing composition assignment and avoids introducing
additional deployables or a shared business module. Reporting inputs, allocations
and snapshots belong to Booking's reporting capability; Payment remains the sole
owner of verified financial source facts and refund-budget accounting. Tickets owns
admission rights, and Identity owns Staff assignments. Each capability accesses
other modules only through their public application contracts.

Local confirmation and refund completion use one Spring-managed database transaction
across participating contracts, rather than independent eventual updates that could
publish resale availability while old Ticket rights remain usable. Provider dispatch
occurs after durable local intent; reconciliation reuses that operation after failure.
External money movement cannot join the local transaction. This preserves D05/D06
without requiring distributed services or duplicate financial ledgers. Future
extraction would require revisiting these transaction guarantees, not just moving files.
