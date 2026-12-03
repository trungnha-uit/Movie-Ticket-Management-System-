# G10 reporting

The Admin Reports child route uses the shared workspace. Booking owns recognition
and report inputs. Payment publishes verified financial events and Tickets owns
accepted admissions. Report dates use the Vietnam calendar.

Deployment supplies `reporting.first-opening` (ISO date) and
`reporting.opening-source` (reference to the operator's opening record). Configure
the earliest actual Cinema opening across the system. Reports do not infer it from
Cinema creation, Showtime scheduling, or the first recorded purchase. A missing
date or reference leaves the report date filter unavailable.

