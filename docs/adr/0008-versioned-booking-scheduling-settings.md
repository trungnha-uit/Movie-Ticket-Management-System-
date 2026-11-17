# Preserve the settings agreed when a Booking or Showtime is created

Status: accepted by the project owner on 2026-11-16, resolving D01 in the [SRS alignment plan](../planning/srs-alignment-plan.md). This replaces the fixed maximum of 10 seats, 10-minute hold and 15-minute buffer as permanent business rules in favor of SRS ID-22, BM21 and QD58–59.

Admin manages one system-wide configuration for `max_seats`, `m_seat_holds` and `m_movie_gap`. Initial values are 10 seats, 10 minutes and 15 minutes respectively. These are initial configuration values, not permanent limits. Cinema check-in opening/closing offsets remain separate per-Cinema settings under ADR 0005.

A Booking captures its maximum seat count and hold duration when the server successfully creates its hold. Its original deadline follows that captured duration. A Showtime captures its buffer when it is created. Later configuration updates apply only to newly created Bookings/Showtimes; retries, reloads and edits to an existing Showtime retain its captured values. Editing a Showtime still validates overlap with its retained buffer and all other applicable Scheduling rules. This preserves existing commitments instead of recalculating them against the latest configuration.

The implementation must preserve the applicable configuration version and values with each record and resolve concurrent configuration updates/record creation consistently. Historical records retain their original rules; migration backfills the former 10/10/15 values for records created under those rules rather than assigning current settings retroactively. Ticket admission limits follow purchased admissions, including when a later maximum is lower or higher.

The owner requested documentation alignment first. API/UI/database implementation remains G1 and is not delivered by this ADR. Subsequent D09 decisions are recorded in [ADR 0016](0016-settings-refund-cutoff-history-and-routes.md): positive integers without approved business ceilings; refund duration is captured at hold creation. Refer there for initialization/transition and cutoff policy. This decision does not authorize changes to refund or counter-sale business rules.
