# Serialize schedule changes with purchases and retain their agreed screening

Implementation decision, 2026-11-28, under SRS QD27, the historical-purchase rules,
ADR0008/0018 and G4. A shared per-Showtime transaction gate for Booking/Payment
writes and an exclusive gate for schedule mutation serialize the check/write
boundary. Scheduling acquires its gate before Movie/Showtime/Hall locks and reads
purchase guards through owning contracts, without locking Booking/Payment rows.
SQL mutation guards use a nonblocking exclusive acquisition, rejecting a busy direct
writer with a retry instead of waiting while holding an implicitly acquired row lock.
Mutations require READ COMMITTED; direct writers using an older repeatable-read
snapshot are rejected rather than trusting stale protection checks.

An expired hold must not authorize a new PENDING attempt after an intervening
schedule change. Scheduling keeps immutable revisions; Booking records the revision
agreed at hold creation. Payment start and confirmation check that agreement after
the shared gate. This permits eligible edits after ended holds while protecting a
late outcome from silently buying an amended screening. Existing records receive
an explicitly labelled G4 baseline, not a fabricated historically captured version;
the migration inserts reference evidence without rewriting their purchase rows.

Separate snapshots are chosen over rewriting Booking timestamps/amounts or blocking
all edits whenever any expired Booking exists. Unused Hall reassignment still must
respect original physical-seat FKs. Verified external results and required reversals
remain Payment's G6 responsibility; recording payment evidence does not itself
authorize fulfillment of a changed or removed screening. No new business states or
application actors' infrastructure permissions are introduced.

V11 derives non-null Movie/Hall foreign keys from each immutable revision's JSON.
This retains the required referenced entities when an eligible current screening
changes Movie or Hall. Admin Booking lists resolve the agreed revision's Movie,
preserving the meaning of expired Booking history after eligible edits.
