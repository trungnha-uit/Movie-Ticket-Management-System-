# Backup, archive and recovery

## Run the isolated rehearsal

Start the disposable `movie-ticket-g1-tests` container, package the backend,
then run `node tests/test-data/run-g11-booking-load.mjs` and
`node tests/test-data/run-g11-backup-drill.mjs`. The drill clones the load fixture
into a disposable source, creates empty verification and recovery databases, and
uses synthetic dependencies with a temporary key outside the repo. It records
cutoff, elapsed time, database fingerprints and package results in
`artifacts/g11-backup/drill.json`. The production job remains inactive under
the owner's isolated-acceptance decision.

## Operator commands

- Provision libpq services `G11_BACKUP_SOURCE_SERVICE` and
  `G11_BACKUP_VERIFY_SERVICE` with separate credentials. The source needs read
  access for the native dump. The verification service points to a fresh
  `g11_*verify` database on a loopback PostgreSQL server. Managed Supabase
  extensions and roles require compatibility with the chosen isolated restore
  environment. Test the actual platform profile before activation.
- Configure absolute mounted storage paths with `G11_BACKUP_ROOT` and
  `G11_ARCHIVE_ROOT` and give the scheduled operator exclusive write access.
  Configure `G11_BACKUP_OPERATOR`, `G11_BACKUP_BUILD`,
  `G11_BACKUP_KEY_VERSION` and an independently protected
  `G11_BACKUP_KEY_FILE` containing a base64 32-byte key. This version of the job
  handles a single configured key version per backup directory.
- Stage the dependency manifest as `G11_BACKUP_DEPENDENCIES`. Include
  `configurationVersion`, `requiredKeyVersions` and `assetInventory`
  with relative `path` and SHA-256 for every exported asset in
  `G11_BACKUP_ASSET_ROOT`. Keep configuration secrets and QR keys in
  independent recovery storage. The encrypted backup includes the asset bytes
  and configuration/key references.
- Run `node scripts/backup/g11-backup.mjs snapshot` weekly. The proposed
  schedule is Monday 03:00 Vietnam time. Each run authenticates the encrypted
  object, restores it in the empty verification target and checks archive
  inventory before publishing a verified manifest or rotating copies. Retention
  keeps 8 Monday-based weekly slots and 12 Vietnam calendar-month slots. A
  shared object remains while any weekly or monthly slot needs it.
- Run `node scripts/backup/g11-backup.mjs audit` independently on the
  scheduler, for example daily at 08:00 Vietnam time. It checks authenticated
  backup objects and fails if no recoverable cutoff is within seven days. Route
  a nonzero exit from either command to the owner-approved operator alert
  channel before enabling a real schedule. The audit does not create a backup.
- Run `node scripts/backup/g11-backup.mjs restore <verified-backup-id>` to
  restore into a separate empty verification target. The command leaves the
  application stopped. Validate service configuration, key recovery and
  post-cutoff business activity before any later activation.

Database update 2026-11-17: V5 now supplies retention/access/package/index/retrieval/
recovery metadata and eligibility guards; see [database guide](../database/README.md).
Its isolated SQL checks do not install this runbook, prove physical transfer/removal,
perform a backup/restore or establish RPO/RTO. The operational steps remain G11 work.

Baseline: [ADR 0017](../adr/0017-backup-and-long-term-transaction-retention.md), owner decision 2026-11-17, SRS DI-03. **Planned G11 runbook, not an installed job or completed drill.** No production commands, credentials, data transfer or deletion are performed by this document. Acceptance [BTR-01–20](../../tests/test-cases/backup-and-long-term-retention.md) is Not Run.

## Before activation

The project owner designates an operator and records the actual database, encrypted storage locations, independent key-recovery access, weekly schedule/timezone, monthly snapshot selection, failure-alert destination and escalation contact outside committed secrets. Confirm who can request retrieval versus operate infrastructure. Admin application permissions alone are insufficient for storage operations.

Inventory database schema/data, archive indexes and manifests/packages, referenced assets, schema/configuration versions and required key versions. Use isolated fixtures to establish that restoration resolves every retained reference and supports original Ticket/history/report meaning. Do not activate primary-detail removal with unproven dependency or key recovery. Unknown last-access history remains ineligible until there is sufficient evidence.

## Scheduled backup

1. Produce a consistent weekly full backup and record its recoverable cutoff, inventory, schema/build version, encryption/key identifiers and integrity checks. Associate a retained verified weekly copy with the monthly slot. The target is RPO ≤7 days; no daily job is required.
2. Verify completeness, integrity, readability with authorized keys and index/package coverage. Mark success only with evidence; failed or missing jobs trigger the configured operator alert and a recovery-gap record.
3. Retain 8 verified weekly and 12 monthly copies; shared physical snapshots keep independent retention references. Rotate only after a verified replacement exists and never remove the sole retained archive source. Keep archive packages indefinitely; do not apply backup expiration to them.

## Long-term transfer

Customer checkout's explicit **Refresh Booking** action records `DETAIL`.
Staff's **Print Ticket** action records `DETAIL_EXPORT` when the original Ticket
is retrieved for printing. The corresponding automated GETs and aggregate reports
leave access timestamps unchanged. Both actions use CSRF and server authorization
and write the V5 append-only audit plus source version without changing purchase
rights or reports.

1. Select completed transaction groups only when last business activity and last intentional detail/export access are each strictly beyond their one-calendar-year anniversary in Vietnam time. Exclude future/active/unresolved data. Do not renew access on scheduled aggregate/backup reads.
2. Capture a coherent group/source version and all dependent facts/snapshots. Write an encrypted versioned package and manifest outside the primary database. Record stable IDs and integrity evidence in the proposed searchable index without publishing an incomplete group as transferred.
3. Validate completeness and restore the package to an isolated target, checking relationships, audit, historical prices/quotes/settings and immutable reports. Failure stops removal; original records remain intact.
4. Recheck current version/access/activity and transaction eligibility under a consistent transfer protocol. Concurrent new reads/events block removal. Finalize index/source state without broken FK/reference resolution; retries recover the same operation. Actual physical schema/protocol must be reviewed in G11 before these steps are executable.

## Retrieve historical details

Admin requests by indexed source identity. Record request time/actor and give archive status rather than a false “Booking not found.” The designated operator supplies authorized read-only details within 24 hours, recording fulfillment time/result. Retain original identities and closed-report versions. Retrieval does not reissue tickets, change seat/admission rights or authorize Customer/Staff access outside existing policy. If missing/corrupt evidence prevents retrieval, record/escalate the failure rather than fabricate an empty purchase.

## Restore and demonstrate recovery

1. Declare incident/start the RTO clock; choose a verified recoverable cutoff and record the RPO gap. Restore to an isolated target with external provider calls, email and side-effecting jobs disabled. Keep credentials out of logs and repository.
2. Restore database and matching archive inventory/configuration/assets; recover keys through the separate secured mechanism. Validate counts, stable IDs, relationships, source deduplication, immutable snapshots, history and archive retrieval against known fixtures/evidence.
3. Identify external payments/refunds and potentially changed seat/admission/refund rights since the backup cutoff. Reconcile original provider operation identities through Payment contracts and restore safe rights from available evidence before enabling affected mutations; do not replay new charges/refunds/admissions or reuse an old pre-check-in count as proof of unused rights. Missing post-cutoff evidence keeps affected writes blocked and is recorded as a recovery gap.
4. Record elapsed time through validated usable service (target RTO ≤24 hours), cutoff gap (RPO ≤7 days), versions and validation artifacts. A test restore never replaces the live database. A real cutover requires an incident-specific concrete plan with verified target, evidence and designated operator; this draft authorizes no live overwrite.

Repeat drills after changes affecting recoverability and retain execution evidence. G11 must establish the operational drill cadence and actual alert routing before rollout; no successful drill is claimed here.
