import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { createHash, randomBytes } from 'node:crypto';
import { mkdtemp, mkdir, readFile, rename, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const fixture = await mkdtemp(join(tmpdir(), 'g11-backup-drill-'));
const keyFile = join(fixture, 'key');
const store = join(fixture, 'backup');
const archive = join(fixture, 'archive');
const inventory = join(fixture, 'inventory.json');
const verificationTarget = () => 'g11_' + randomBytes(6).toString('hex') + '_verify';
const target = verificationTarget();
const sourceDb = 'g11_' + randomBytes(6).toString('hex') + '_source';
const evidence = 'artifacts/g11-backup';
const asset = 'chronicles-of-dust.png';
const psql = ['exec', 'movie-ticket-g1-tests', 'psql', '-X', '-q', '-U', 'g1_tests', '-v', 'ON_ERROR_STOP=1'];
const sql = (db, statement) => execFileSync('docker', [...psql, '-d', db, '-tAc', statement], {
    encoding: 'utf8', windowsHide: true,
}).trim();

await mkdir(archive);
await mkdir(evidence, { recursive: true });
await writeFile(keyFile, randomBytes(32).toString('base64'), { flag: 'wx', mode: 0o600 });
await writeFile(inventory, JSON.stringify({
    requiredKeyVersions: [], configurationVersion: 'isolated-load-fixture-v1',
    assetInventory: [{ path: asset,
        sha256: createHash('sha256').update(await readFile(join('frontend/public/images', asset))).digest('hex') }],
}));

const env = {
    ...process.env, G11_BACKUP_ISOLATED: '1', G11_BACKUP_TEST_VERIFY_DB: target,
    G11_BACKUP_TEST_SOURCE_DB: sourceDb,
    G11_BACKUP_ROOT: store, G11_ARCHIVE_ROOT: archive, G11_BACKUP_KEY_FILE: keyFile,
    G11_BACKUP_KEY_VERSION: 'test-only', G11_BACKUP_OPERATOR: 'isolated-fixture',
    G11_BACKUP_BUILD: execFileSync('git', ['rev-parse', 'HEAD'], { encoding: 'utf8' }).trim(),
    G11_BACKUP_DEPENDENCIES: inventory, G11_BACKUP_ASSET_ROOT: join(process.cwd(), 'frontend/public/images'),
    G11_BACKUP_SOURCE_SERVICE: '', G11_BACKUP_VERIFY_SERVICE: '',
};
const job = (mode, id, database = target) => JSON.parse(execFileSync(process.execPath, ['scripts/backup/g11-backup.mjs', mode, ...(id ? [id] : [])], {
    encoding: 'utf8', env: { ...env, G11_BACKUP_TEST_VERIFY_DB: database }, windowsHide: true,
}));
const incident = Date.now();
sql('g1_tests', 'create database ' + sourceDb + ' template g11_load_tests');
const booking = sql(sourceDb, await readFile('tests/test-data/g11-archive-fixture.sql', 'utf8'));
assert.match(booking, /^[a-f0-9-]{36}$/);
sql('g1_tests', 'create database ' + target);
const manifest = job('snapshot');
assert.equal(manifest.assets, 1);
assert.equal(job('audit').latest.id, manifest.header.id);
assert.throws(() => job('snapshot')); // Nonempty target cannot replace the verified copy.
assert.equal(job('audit').latest.id, manifest.header.id);
const object = join(store, manifest.header.id + '.aesgcm');
await rename(object, object + '.quarantined');
try {
    assert.throws(() => job('audit'));
} finally {
    await rename(object + '.quarantined', object);
}
const recoveryTarget = verificationTarget();
sql('g1_tests', 'create database ' + recoveryTarget);
const recovered = job('restore', manifest.header.id, recoveryTarget);
assert.equal(recovered.status, 'DATABASE_RESTORED');
assert.equal(recovered.applicationStarted, false);

const fingerprint = `select json_build_object('bookings', (select count(*) from movie_app.bookings),
    'seatLines',(select count(*) from movie_app.booking_seats),
    'closedReports',(select count(*) from movie_app.report_snapshots),
    'reportSnapshotHash',(select md5(coalesce(string_agg(to_jsonb(t)::text,'' order by id),'')) from movie_app.report_snapshots t),
    'bookingHash',(select md5(coalesce(string_agg(to_jsonb(t)::text,'' order by id),'')) from movie_app.bookings t))`;
const source = JSON.parse(sql(sourceDb, fingerprint));
const restored = JSON.parse(sql(recoveryTarget, fingerprint));
assert.ok(source.bookings >= 50);
assert.ok(source.closedReports >= 1);
assert.equal(restored.bookings, source.bookings);
assert.equal(restored.seatLines, source.seatLines);
assert.equal(restored.reportSnapshotHash, source.reportSnapshotHash);
assert.equal(restored.closedReports, source.closedReports);
assert.equal(restored.bookingHash, source.bookingHash);
const results = {
    status: 'PASS', manifest, source, restored, sourceDb, verificationTarget: target, recoveryTarget,
    cutoffCheckMs: job('audit').gapMs, elapsedThroughDatabaseValidationMs: Date.now() - incident,
    missingObjectDetected: true, nonemptyTargetRejected: true,
};

const archiveJob = (mode, id, ...args) => JSON.parse(execFileSync(process.execPath, ['scripts/backup/g11-archive.mjs', mode, id, ...args], {
    encoding: 'utf8', windowsHide: true,
    env: { ...env, G11_ARCHIVE_KEY_FILE: keyFile, G11_ARCHIVE_KEY_VERSION: env.G11_BACKUP_KEY_VERSION,
        G11_ARCHIVE_OPERATOR: env.G11_BACKUP_OPERATOR },
}));
const archived = archiveJob('copy', booking);
assert.equal(archived.status, 'VERIFIED');
assert.deepEqual(archiveJob('copy', booking), archived);
const request = sql(sourceDb, `insert into movie_app.archive_retrieval_requests(booking_id, requested_by)
    select '${booking}', id from movie_app.users where role='ADMIN' and status='ACTIVE' order by id limit 1 returning id`);
const destination = join(fixture, 'retrieved-booking.json');
assert.equal(archiveJob('retrieve', request, destination).withinDeadline, true);
assert.equal(JSON.parse(await readFile(destination, 'utf8')).booking.id, booking);
assert.equal(sql(sourceDb, `select count(*) from movie_app.transaction_access_audit where booking_id='${booking}' and purpose='DETAIL_EXPORT'`), '1');
assert.equal(sql(sourceDb, `select count(*) from movie_app.booking_seats where booking_id='${booking}'`), '1');
assert.throws(() => archiveJob('copy', booking)); // The recent retrieval invalidated automatic eligibility.
results.archive = { ...archived, fulfilledWithinDeadline: true, recentAccessStopsCopy: true };
const archiveVerifier = verificationTarget();
sql('g1_tests', 'create database ' + archiveVerifier);
const fullInventory = job('snapshot', undefined, archiveVerifier);
assert.equal(fullInventory.archiveObjects, 1);
assert.equal(job('audit').latest.id, fullInventory.header.id);
assert.equal(fullInventory.retention.weekly[Object.keys(fullInventory.retention.weekly)[0]], fullInventory.header.id);
assert.equal(fullInventory.retention.monthly[Object.keys(fullInventory.retention.monthly)[0]], fullInventory.header.id);
const archiveObject = join(archive, archived.id + '.aesgcm');
assert.ok((await readFile(archiveObject)).length > 28);
const missingArchiveVerifier = verificationTarget();
sql('g1_tests', 'create database ' + missingArchiveVerifier);
await rename(archiveObject, archiveObject + '.quarantined');
try {
    assert.throws(() => job('snapshot', undefined, missingArchiveVerifier));
    assert.equal(job('audit').latest.id, fullInventory.header.id);
} finally {
    await rename(archiveObject + '.quarantined', archiveObject);
}
results.verifiedBackupWithArchive = fullInventory.header.id;
results.failedReplacementPreservesVerifiedBackup = true;
await writeFile(join(evidence, 'drill.json'), JSON.stringify(results, null, 2) + '\n');
console.log(JSON.stringify(results, null, 2));
