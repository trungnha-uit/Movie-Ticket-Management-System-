# G10 reporting

The Admin Reports child route uses the shared workspace. Booking owns recognition
and report inputs. Payment publishes verified financial events and Tickets owns
accepted admissions. Report dates use the Vietnam calendar.

Deployment supplies `reporting.first-opening` (ISO date) and
`reporting.opening-source` (reference to the operator's opening record). Configure
the earliest actual Cinema opening across the system. Reports do not infer it from
Cinema creation, Showtime scheduling, or the first recorded purchase. A missing
date or reference leaves the report date filter unavailable.


BM23 inputs use a Cinema-scoped source key, an occurrence date, a reference
and an amount in VND. Editing a source appends a revision with optimistic
concurrency. V5 allocates only the difference between revisions. Profit remains
incomplete until each required component has documented evidence, including
explicit zero where applicable.

From Reports, choose **Record profit inputs** and enter a Cinema, occurrence
date in an ended month, amount and source evidence. Save opens the report for
that Cinema and month. Record B for external
concession activity only. Online concessions post from verified payment and
refund evidence to BM23 B on the Showtime basis, while ticket money posts to A.
BM22 includes the entire verified collection or refund on its occurrence basis.

Local development includes verified Test and Sandbox payments and completed
refunds in the Overview revenue chart, the Revenue view and its Excel export.
Test evidence uses the provider
occurrence date and leaves accounting allocations and profit snapshots intact.

Closing is per Cinema, kind and ended month. Revenue closes the whole month
across all payment methods. BM23 requires documented input for every component.
Draft profit can be viewed across all Cinemas; each must have its own inputs.
Reads preserve each closed scope and list its saved version, actor and cutoff.
Late evidence retains its original dates and is posted once on the first day of
the next open month. V17 and [ADR 0021](../adr/0021-reporting-runtime-snapshots.md)
document the source-write and close serialization.

Revenue and profit reads materialize a versioned view with its own ID and
database cutoff. Excel uses that exact payload, including its filters, snapshot
IDs and evidence. The server retains up to 32 views per instance for 15 minutes,
scoped to the Admin account. An expired or evicted view prompts the Admin to
run the report again. Saved monthly snapshots remain in PostgreSQL.

The workbook contains the summary, recognition sources, closed versions and,
for BM23, external input history. Source references and Cinema names are typed
as text cells. Financial values that exceed Excel's exact numeric precision are
preserved as text.

Overview uses verified BM22 net for its period chart and counts accepted actual
admissions by check-in time. Tickets resolves attendance through the historical
Movie reference in the purchased screening. Both online and cash sales count
once per actual admission, including groups using the same Ticket separately.
