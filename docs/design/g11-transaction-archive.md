# G11 transaction archive

The isolated implementation uses the existing V5 retention, audit, package,
index and request records. The native archive job reads one Booking and its
dependent facts from a single SQL statement snapshot. The encrypted payload
contains the Booking and seat lines, captured screening and settings, physical
seat records and master references, original customer or buyer snapshots,
Payment Attempts and their quotes/events, cash receipt, Ticket ciphertext,
admissions, refund/reversal evidence, financial allocations and access audit.
Closed reports remain canonical in the database. The package retains the
allocation identities used by closed report manifests. Live database and archive
permissions remain separate from App Admin.

The copy command checks both V5 eligibility and the captured Showtime's
admission window. It compares the entire group with the independently restored
database, encrypts the package with AES-256-GCM and confirms readback. Package
identity is deterministic per Booking and retention source version. V5 checks
version, eligibility and restore evidence when the index publishes
`VERIFIED`. A newer business event makes the old verified copy unavailable to
new Admin lookups. Reopening or exporting a Booking renews access evidence.

On Admin Bookings, search using the exact Booking reference with no date
restriction. Admin can submit a CSRF-protected request for verified or archived
details and receives a persisted 24-hour deadline. Requests are idempotent
for an Admin, Booking and request key. Admin responses contain no storage path,
key, or decrypted contents.

The designated operator runs `node scripts/backup/g11-archive.mjs copy <booking-id>`
against the configured source and a restored `g11_*verify` database. To fulfill
an Admin request, use
`node scripts/backup/g11-archive.mjs retrieve <request-id> <private-output-path>`.
Configure `G11_ARCHIVE_SOURCE_SERVICE`, `G11_ARCHIVE_VERIFY_SERVICE`,
`G11_ARCHIVE_ROOT`, `G11_ARCHIVE_OPERATOR`, `G11_ARCHIVE_KEY_VERSION` and an
independently stored `G11_ARCHIVE_KEY_FILE`. Retrieval writes a new read-only
file outside the repository and archive tree. It records package integrity,
operator, result, completion time and intentional export. It has no payment,
refund, Ticket issuance or admission write path.

## Primary removal gate

The job publishes `VERIFIED`. V1/V4/V5 reference primary Booking and seat
identities from allocation and refund rights. Immutable money/report sources
also reference Payment Attempts, events, reversals and cash receipts directly.
Removing those records under the installed schema would break references or
lose immutable reporting evidence. Promotion to `ARCHIVED` with reduced
primary detail requires a reviewed dependency migration and a proof using
populated partial refunds, check-ins and closed reports. Preserve the Booking
and dependent identities until both the online contracts and reporting can
resolve a stable stub and package version. The recovery drill keeps primary
records and accounts for both source and archived evidence.
