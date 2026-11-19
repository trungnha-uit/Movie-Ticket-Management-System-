# Versioned Booking settings — G1

Booking owns `BookingSettings` and its JDBC adapter. Admin GET/PUT
`/api/v1/admin/settings` uses the session actor, server authorization, CSRF on PUT
and `Cache-Control: no-store`. PUT supplies `expectedVersion`, `maxSeats`,
`holdMinutes`, `bufferMinutes`, `refundMinutes`. All fields are required; unknown
fields are rejected. Values are JSON integer tokens in 1–2147483647, matching the
SQL `positive_setting` domain; fractions, strings, booleans and overflow are 400.
This is representation, not a business ceiling. Defaults remain 10/10/15/180.

The version is a positive database bigint (API int64), distinct from the four int32
values. Responses include `changedAt` (the database effective/publication time)
and `changedBy` (null only for the initial owner policy). No future-effective
publication is offered. Immutable version rows are the audit trail; the current
pointer changes in the same transaction. A stale version returns 409 without
publication. Reload is explicit; there is no automatic overwrite or retry of PUT.

`capture()` holds a shared lock on the current pointer until the calling creation
transaction commits. Scheduling consumes this public contract; other modules never
read Booking's settings tables. The SQL creation triggers independently enforce a
coherent captured version. Existing snapshots are immutable. Payment retry must
load the original Booking, never create a fresh deadline from global settings.

Use checked minute arithmetic (long seconds in Java, PostgreSQL interval arithmetic
in SQL); timestamp overflow aborts the entire creation transaction. Java accepts
finite resulting times from -4712-01-01 inclusive to +294277-01-01 exclusive.
SQL remains authoritative for its timestamp microsecond precision. Never clamp or
round. Cinema admission offsets remain Venue data.

Public GET `/api/v1/booking/settings` supplies only `version` and `maxSeats`, with
no Admin audit identity. The demo seat-selection/checkout UI uses this guidance,
refreshes on window focus and blocks continuation when loading fails or selection
exceeds the refreshed maximum. Deselection is always possible. It creates no real
hold; G5 must revalidate the current version atomically at acquisition and use
persisted Booking snapshots for all subsequent reads/retries.

G1 reviewed `admitted_count`, `requested_count`, consistency functions and fixed
`1-10` messages: installed V3/V4 already replace the fixed constraints/function.
Check-in follows Ticket purchased usable rights, independently of current settings.
Preserved V1 text is historical source, not an active function after upgrade.

The Admin settings form uses the same layout and session scope as other Admin
pages, with no root `/setting` alias. It loads directly rather than caching a draft
in the list/report store. A successful save shows the returned version/audit;
409 keeps the draft, disables further saving and offers explicit reload. A lost
response is not automatically retried. Frontend password-login return validation
recognizes the canonical settings route. Google is Customer-only and does not
allow Admin workspace return routes. External/unapproved return URLs remain
rejected. Shared request correlation satisfies the G0 HTTP contract.

Delivery and verification are tracked in [G1 report](../reports/g1-implementation.md).
