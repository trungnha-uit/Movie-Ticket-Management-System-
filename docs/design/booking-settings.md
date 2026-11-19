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

Delivery and verification are tracked in [G1 report](../reports/g1-implementation.md).
