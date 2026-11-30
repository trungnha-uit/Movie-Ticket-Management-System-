# G4 Scheduling acceptance

SRS ID04/10/11; BM11/12; QD25-29; UC22/12. Related CFG11-15, SRH workspace cases.

| Case | Scenario | Expected | Executable layer |
|---|---|---|---|
| G4-01 | Create DRAFT, edit/publish/move unused Hall, then remove | Complete hierarchy, exact inventory, Vietnam time, logical removal, permanent old Hall lock | Native HTTP + real TestCafe |
| G4-02 | Change global buffer then edit old/create new Showtime; stale version | Old snapshot retained, new captures current, stale edit 409 | Native HTTP |
| G4-03 | Invalid price/offset/hierarchy, archived Movie, other roles/missing CSRF | Atomic rejection without a Showtime; 400/409/403/401 as applicable | Native HTTP |
| G4-04 | 120-minute film at 19:00 with retained 15/7-minute buffers | 21:14/21:06 conflict; 21:15/21:07 allowed, conflict details identify the screening | Native HTTP + real TestCafe |
| G4-05 | Concurrent same-Hall create; independent Halls | Same Hall cannot overlap in application or DB; other Halls can share time | Native concurrent HTTP + independent PostgreSQL connections |
| G4-06 | Edit/remove with confirmed, live HELD or unresolved payment | Contract and DB guards reject all mutation paths | Native HTTP + PostgreSQL |
| G4-07 | Race mutation against hold/payment creation or transition | One serialized result; no protected purchase can appear between check/write | Independent PostgreSQL connections; observed advisory blocking |
| G4-08 | Public Movie/Location/Cinema/Vietnam-date query | Only applicable published upcoming screenings, real IDs, no independent location flag | Native anonymous HTTP + real TestCafe; mocked filter/retry regression |
| G4-09 | All BOOKED versus all HELD, then real Showtime navigation | Sold Out stays visible/disabled only for all BOOKED; all HELD temporary; no fake hold | Native inventory/API + real TestCafe |
| G4-10 | Header Location change; Cinema/day change; past/invalid date link at Vietnam midnight; future year rollover | Only Cinema selector in filters; no labels/Date/Refresh duplicates. Header updates query and Cinema choices, resets Cinema/page; day changes retain Cinema. No past-day query; invalid/past links use today; future tiles cross year boundary | Mocked TestCafe |

Items 1-2: seven native tests (six HTTP, one independent-connection persistence)
and two real-backend TestCafe workflows pass on 2026-11-28. Planned rows remain
Not Run until their specific delivery executes. Direct DB contention is observed
through pg_blocking_pids; the exclusion loser returns SQLSTATE 23P01.

Item 3 additionally verifies both gate winners (hold/mutation), a waiting hold
capturing the committed edited revision, immutable revision evidence, stale
transaction clocks crossing a real one-minute deadline, expired FAILED versus
unresolved PENDING attempts, original Movie history after eligible edits, retained
Movie foreign keys, and rejection of direct repeatable-read mutation. The deadline
test waits until its captured server deadline; it does not disable constraints.
QD27 purchase races are verified through native transactions, not browser mocks.

Item 4 adds three native API cases: Vietnam-day boundaries, hierarchy/publication/
pagination, BOOKED/HELD/mixed availability without writes, hidden details and
validation/security. Two new real-backend browser cases verify public filters,
visible disabled Sold Out versus temporary holds, real-ID handoff and missing-ID
recovery without demo inventory. Two mocked TestCafe cases cover retry and filter
reset/pagination. See the G4 report for execution counts; no G5 hold is claimed.
