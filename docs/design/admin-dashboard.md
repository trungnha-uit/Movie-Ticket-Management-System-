# Admin dashboard

The `/admin` page (also available at `/admin/dashboard`) is the ADMIN-only workspace
for ID-04. Its original sidebar brand, WORKSPACE/PLATFORM groups, Back to cinema,
access card and account footer are preserved. Overview is the default at `/admin`
and `/admin/dashboard`; Movie, User and Booking are child routes at `/admin/movies`,
`/admin/users` and `/admin/bookings`. The earlier Movie/Revenue section anchors
are replaced by real section navigation. See [Movie creation](admin-movies.md).

**Change password** is available in the sidebar and prompts for the
current password. **Reset password** in Users applies to Cinema Staff rows.
See [workspace password management](identity.md#workspace-password-management).

G1 delivery 2026-11-19 adds a fifth WORKSPACE item, Settings, at `/admin/settings`
in this same layout. It loads the current configuration directly, uses optimistic
PUT with CSRF, and requires explicit reload on version conflict. Settings are not
stored in the list/report prefetch cache. See [settings design](booking-settings.md)
and [G1 verification](../reports/g1-implementation.md). Earlier planned-settings
notes below describe the ADR decision date.

The authorized parent route owns the sidebar and header; children use `<Outlet />`.
React Router links replace content without reloading the document, remounting the
sidebar or checking the session again. Pagination fetches the next data page inside
that layout. Direct URLs and Back/Forward work. Legacy `?tab=users|bookings` URLs
redirect to the matching child route.

The sidebar scrolls its navigation and access card within the workspace height.
The account footer and Sign out stay visible on desktop and in the mobile menu
while users scroll through the links.

## Background data loading

After Identity confirms ADMIN access, the shared layout owns an in-memory data
store scoped to that mounted account. The visible page starts first; a deferred
task preloads the 30-day Overview and the first 25 Movie/User/Booking records. Hover or
keyboard focus on a sidebar section also warms its default data. It never loads
all Booking pages or sends a mutation speculatively.

Tab/page/search/period keys share pending requests and retain successful results.
Opening a cached view renders it immediately while checking the backend again;
window focus also refreshes the active view. Background prefetch reuses results
younger than 30 seconds. Each list keeps a working set of 20 page/search entries,
retaining any actively observed entry during eviction. Each report period has its
own entry. A temporary refresh failure keeps the previous result with an explicit
retry notice; initial failures still show the normal error state.

Successful Movie creation invalidates catalog pages/searches and Overview counts.
Successful user status writes update every cached occurrence and cancel older
reads so a late response cannot restore the old status. An API 401/403 clears the
entire store and removes Admin content. Leaving the Admin layout or signing out
aborts pending reads and clears stored results. The store is recreated on each
Admin visit and keyed to the authenticated account; it uses no localStorage,
sessionStorage or persistent HTTP cache. API responses retain `no-store` headers.

Prefetch hides latency only once the request has finished; the first request and
a backend cold start can still require waiting. This change does not reduce query
execution time or replace server authorization.

## Account and Booking management

**Add Staff** in Users calls `POST /api/v1/admin/users/staff` with the name,
email and initial password. The Admin and CSRF checks run on the server.
Success returns 201 and refreshes the list around the new account so the Admin
can use **Assign Cinema**. Reusing an email returns 409. See
[Staff provisioning](../adr/0022-admin-staff-provisioning.md).

The primary form actions in Users, Settings, Showtimes and Venues share one
Admin button style with explicit foreground, background, hover and focus colors.

- `GET /api/v1/admin/users?page=0&size=25&q=` returns accounts across all roles,
  including inactive accounts. Search matches name/email on the server. The response
  contains `items`, `total`, `page`, `size`; passwords and provider credentials are excluded.
- `POST /api/v1/admin/users/{id}/status` accepts `{status: "ACTIVE" | "SUSPENSE"}`.
  Server-side ADMIN authorization and a fresh CSRF token are required. Identity
  locks the target account for the transaction. Self-updates and pending-verification
  accounts are rejected; an unverified Customer cannot be activated. Repeating the
  current status is a no-op. No role, password, email, Booking or Ticket is changed.
- `SUSPENSE` blocks password and Google login. Existing sessions are rejected on
  their next request through the existing active-account/version check. Reactivation
  preserves identity and requires a new sign-in; it cannot revive an old session.
  Existing `DISABLED` values remain supported.
- `GET /api/v1/admin/bookings?page=0&size=25` returns every Booking state and date,
  sorted newest first, with original currency, total, seat count, customer and movie.
  It is separate from the historical eight-row overview subset. There is no
  30-day history filter for Admin. Movie/customer references are resolved through
  module application contracts. Both lists use bounded pages of 1–100 records.
- All management responses use `Cache-Control: no-store`. Anonymous callers receive
  401 and other roles 403. The frontend removes list content on either response.
- Apply [V2](../../backend/src/main/resources/db/migration/V2__account_suspense_status.sql)
  after V1 before using status updates. It extends the existing account status CHECK
  without rewriting existing rows. Backend startup does not apply migrations.

The current workspace implements no cancellation button, Booking mutation or
cancellation mail. The owner decision on 2026-11-16 now authorizes Customer full/partial
refund requests with Admin review under [ADR 0009](../adr/0009-customer-refund-approval.md);
G9 implementation is pending. Admin only processes Customer-originated requests,
not arbitrary cancellations of confirmed Bookings. Submission/approval does not
establish verified completion. D05 is now resolved in
[ADR 0012](../adr/0012-refund-completion-seat-release.md): approval plus verified
successful refund is required for release. Uncertainty keeps blocks/budget;
safe unsuccessful closure restores rights without resale release. D06 is now
resolved by [ADR 0013](../adr/0013-refund-admission-eligibility-and-counts.md):
no new requests after first entry, existing pre-entry requests continue alongside
unblocked entry, and usable rights follow E=N-A-R-B. Refund policy remains D09
in the [planning record](../planning/admin-booking-cancellation-considerations.md).
Refund/cancellation email notifications remain deferred.

## Overview

The Overview tab displays the existing report, metric cards, revenue chart, genre
breakdown, recent Bookings and top Movies. Its report definitions follow.

## Access and navigation

D10 [ADR 0017](../adr/0017-backup-and-long-term-transaction-retention.md) requires
all-date Booking search to retain indexed results/status for long-term archives.
Admin can request historical details; a designated operator supplies read-only data
within 24h. This grants no storage/backup/restore privileges and does not create new
Ticket/admission rights. G11 must implement indexed lookup/source contracts without
silently losing archived transactions from historical reporting. Current list/query
code has no archive reader; this is a target, not a completed UI capability.

D09 [ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md) preserves
existing /admin child routes; Scheduling/settings targets are /admin/showtimes and
/admin/settings, not root /showtimes or /setting aliases. Staff targets are /staff,
/staff/bookings, /staff/checkin and /staff/create-booking. New screens are planned,
not implemented by this decision. /admin/settings will edit all four positive-integer
settings, initially 10/10/15/180 with no approved business ceilings; require Admin,
CSRF, coherent version/audit and explicit validation of technical representation.

The page checks `/api/v1/identity/me` before mounting the dashboard. Anonymous
visitors go to `/login?returnTo=%2Fadmin`; Customers and Cinema Staff see 403.
An unavailable Identity service displays a retry state without rendering reports.
Only ADMIN accounts see the dashboard entry in the site header. Password login
with ADMIN and the default home destination opens `/admin`; an explicit return
destination is preserved. Admin accounts remain provisioned, never publicly
registered.

`GET /api/v1/admin/dashboard?days=30` independently requires ADMIN through the
existing Spring Security URL policy and controller method authorization. It
returns `Cache-Control: no-store`. An expired session returns 401; other roles
receive 403. Client state cannot authorize this endpoint. Both errors remove
report content on the frontend. No schema or account provisioning is changed.

## Read contracts and metric definitions

G10 adds [Reports](g10-reporting.md) at `/admin/reports`. This route provides
BM22/BM23 filters, source data, monthly closing and Excel export. The Overview
links to Reports for export and compares the selected 7, 30 or 90 Vietnam
calendar days with the immediately preceding period of equal length.

- Total users covers all registered and provisioned accounts. Active movies
  covers the current active catalog.
- Paid bookings counts distinct Bookings with actual verified collections.
  Net revenue uses actual BM22 allocations in original VND, including completed
  refunds and closed-period adjustments on their posting date.
- Top Movies and the genre chart use Tickets' accepted admission counts by
  check-in time. Catalog supplies display details for historical Movie IDs.
- Recent Bookings remains an operational list with original amounts, currency
  and status. Its data has its own Booking creation-time filter.

The Overview uses a read-only repeatable-read transaction.

## Verification

`AdminAccountStatusTests`, `AdminManagementSecurityTests` and `AdminBookingsTests`
cover suspension/reactivation, registration guards, password/Google/session denial,
bounded lists, original currency/status preservation, roles and CSRF.
TestCafe `admin-dashboard.test.js` covers the Overview/User/Booking workspace,
status editing, pagination/search, denied access, empty/error states and mobile tabs.
It also asserts the sidebar node and browser document survive navigation, with
no additional session check during section changes. Its responses are fixtures; it sends no real mail
or live account updates.

`AdminDashboardSecurityTests` exercises the overview's Spring Security configuration
with mocked reporting dependencies, without a database. `AdminDashboardTests`
checks Vietnam period boundaries, booking aggregation and original currency/
status preservation. These checks are not a substitute for data-backed integration tests.

`node --test tests/test-data/check-admin-prefetch.mjs` verifies shared pending reads,
cached refreshes, mutation/read races, scope cleanup, retries and 401/403 invalidation
against the actual frontend store without a database. TestCafe also verifies a
prefetched User list is visible while a simulated 2.5-second refresh is pending,
and a later access denial removes that cached content.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot'
cd backend
.\mvnw.cmd -B -ntp '-Dtest=AdminAccountStatusTests,AdminManagementSecurityTests,AdminBookingsTests,AdminDashboardTests,AdminDashboardSecurityTests' test
cd ..
$env:PAGE_TEST_SUITES = 'admin-dashboard'
npm.cmd run test:e2e:pages
Remove-Item Env:PAGE_TEST_SUITES
```

Frontend build and lint remain `npm.cmd run build:frontend` and
`npm.cmd run lint:frontend`. Data-backed reporting requires the existing V1 schema
and backend database read privileges. No live database is modified by these
focused checks.
