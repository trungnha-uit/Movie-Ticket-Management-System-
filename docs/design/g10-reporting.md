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
