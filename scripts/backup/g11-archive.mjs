import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { createCipheriv, createDecipheriv, createHash, randomBytes, randomUUID } from 'node:crypto';
import { link, readFile, realpath, unlink, writeFile } from 'node:fs/promises';
import { isAbsolute, join, parse, relative, resolve, sep } from 'node:path';

const uuid = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/;
const hash = bytes => createHash('sha256').update(bytes).digest('hex');
const group = await readFile(new URL('./g11-archive-group.sql', import.meta.url), 'utf8');
const source = process.env.G11_ARCHIVE_SOURCE_SERVICE;
const verifier = process.env.G11_ARCHIVE_VERIFY_SERVICE;
const keyReference = process.env.G11_ARCHIVE_KEY_VERSION;
const operator = process.env.G11_ARCHIVE_OPERATOR;

function query(target, statement, parameters = {}) {
    const args = ['-X', '-qAt', '-v', 'ON_ERROR_STOP=1'];
    for (const [name, value] of Object.entries(parameters)) args.push('-v', `${name}=${value}`);
    if (process.env.G11_BACKUP_ISOLATED === '1') {
        const db = target === 'source' ? process.env.G11_BACKUP_TEST_SOURCE_DB : process.env.G11_BACKUP_TEST_VERIFY_DB;
        assert.match(db ?? '', target === 'source' ? /^g11_[a-f0-9]{12}_source$/ : /^g11_[a-f0-9]{12}_verify$/);
        return execFileSync('docker', ['exec', '-i', 'movie-ticket-g1-tests', 'psql', '-U', 'g1_tests', '-d', db, ...args], {
            input: statement, encoding: 'utf8', windowsHide: true, maxBuffer: 64 * 1024 * 1024, stdio: ['pipe','pipe','pipe'],
        }).trim();
    }
    const service = target === 'source' ? source : verifier;
    assert.match(service ?? '', /^[\w-]+$/);
    assert.notEqual(source, verifier);
    return execFileSync('psql', ['-d', 'service=' + service, ...args], {
        input: statement, encoding: 'utf8', windowsHide: true, maxBuffer: 64 * 1024 * 1024, stdio: ['pipe','pipe','pipe'],
    }).trim();
}

function inside(dir, path) {
    const part = relative(dir, path);
    return part === '' || (!isAbsolute(part) && part !== '..' && !part.startsWith('..' + sep));
}

function recover(bytes, key, id) {
    const decipher = createDecipheriv('aes-256-gcm', key, bytes.subarray(0, 12))
        .setAAD(Buffer.from(id)).setAuthTag(bytes.subarray(12, 28));
    return Buffer.concat([decipher.update(bytes.subarray(28)), decipher.final()]);
}

async function writeEncrypted(path, id, contents, key) {
    const nonce = randomBytes(12);
    const cipher = createCipheriv('aes-256-gcm', key, nonce).setAAD(Buffer.from(id));
    const ciphertext = Buffer.concat([cipher.update(contents), cipher.final()]);
    const temp = path + '.' + randomUUID() + '.partial';
    await writeFile(temp, Buffer.concat([nonce, cipher.getAuthTag(), ciphertext]), { flag: 'wx', mode: 0o600 });
    try {
        await link(temp, path);
    } catch (error) {
        if (error.code !== 'EEXIST') throw error;
    } finally {
        await unlink(temp);
    }
    const saved = await readFile(path);
    assert.deepEqual(recover(saved, key, id), contents, 'Existing package does not match the verified group');
    return hash(saved);
}

async function copy(booking, root, key) {
    assert.equal(query('source', `select count(*)
        from movie_app.eligible_transaction_archives e
        join movie_app.booking_screening_revisions br using(booking_id)
        join movie_app.showtime_revisions sr using(showtime_id,version)
        join movie_app.halls h on h.id=(sr.definition->>'hall_id')::uuid
        join movie_app.cinemas c on c.id=h.cinema_id
        where e.booking_id=:'booking'::uuid and clock_timestamp() >
          (sr.definition->>'starts_at')::timestamptz + make_interval(mins=>c.check_in_closes_after_minutes)
        `, { booking }), '1', 'Booking is ineligible for archive');
    const target = query('verify', `select current_database() where
        inet_server_addr() is null or inet_server_addr() <<= inet '127.0.0.0/8' or inet_server_addr()=inet '::1'`);
    assert.match(target, /^g11_.*verify$/, 'Use an isolated restored verifier database');
    const rows = query('source', group, { booking });
    assert.ok(rows, 'Booking dependencies are incomplete');
    const contents = Buffer.from(rows);
    const payload = JSON.parse(rows);
    const version = payload.retention.source_version;
    assert.ok(Number.isSafeInteger(version) && version > 0);
    assert.equal(payload.booking.id, booking);
    assert.equal(payload.bookingSeats.length, payload.booking.seat_count);
    assert.equal(payload.physicalSeats.length, payload.bookingSeats.length);
    assert.ok(payload.settings && payload.screening && payload.screeningSettings && payload.hall
        && payload.booking.status !== 'REVERSAL_PENDING');
    assert.ok(payload.booking.status !== 'CONFIRMED' || payload.ticket, 'Confirmed Booking is missing its Ticket');
    assert.equal(query('verify', group, { booking }), rows, 'Restored database group differs from the source');

    const digest = hash(Buffer.from(`v1:${booking}:${version}`));
    const id = `${digest.slice(0, 8)}-${digest.slice(8, 12)}-5${digest.slice(13, 16)}-8${digest.slice(17, 20)}-${digest.slice(20, 32)}`;
    const sha = await writeEncrypted(join(root, id + '.aesgcm'), id, contents, key);
    query('source', `
        begin;
        insert into movie_app.archive_packages (id,object_uri,format_version,encryption_key_reference,sha256,
            manifest,copied_at,integrity_verified_at,restore_verified_at,verification_evidence)
        values (:'id'::uuid,:'object',1,:'key',:'sha',jsonb_build_object('bookingId',:'booking','sourceVersion',:'version'::bigint,
            'lastBusinessActivityAt',:'activity'),
            clock_timestamp(),clock_timestamp(),clock_timestamp(),jsonb_build_object('restoredDatabase',:'target','operator',:'operator'))
        on conflict (id) do nothing;
        insert into movie_app.transaction_archive_index (booking_id,package_id,source_version,state)
        values (:'booking'::uuid,:'id'::uuid,:'version'::bigint,'VERIFIED')
        on conflict (booking_id) do update set package_id=excluded.package_id, source_version=excluded.source_version, state=excluded.state
        where transaction_archive_index.state<>'ARCHIVED' and transaction_archive_index.source_version<excluded.source_version;
        commit;
    `, { booking, version, id, object: id + '.aesgcm', key: keyReference, sha, target, operator,
        activity: payload.retention.last_business_activity_at });
    assert.equal(query('source', `select a.package_id from movie_app.transaction_archive_index a
        join movie_app.archive_packages p on p.id=a.package_id
        where a.booking_id=:'booking'::uuid and a.source_version=:'version'::bigint and p.sha256=:'sha'`,
    { booking, version, sha }), id, 'Archive is no longer current');
    return { status: 'VERIFIED', booking, id, version, primaryRetained: true };
}

async function retrieve(request, destination, root, key) {
    assert.ok(isAbsolute(destination), 'Use an absolute private output path');
    const { dir, base } = parse(destination);
    const output = join(await realpath(dir), base);
    assert.ok(!inside(root, output) && !inside(resolve('.'), output), 'Keep retrieval outside storage and the repository');
    const data = query('source', `
        select jsonb_build_object('id',p.id,'sha256',p.sha256,'booking',r.booking_id,
            'keyVersion',p.encryption_key_reference,'fulfilled',r.fulfilled_at is not null)
        from movie_app.archive_retrieval_requests r
        join movie_app.transaction_archive_index a using(booking_id)
        join movie_app.archive_packages p on p.id=a.package_id
        join movie_app.transaction_retention t using(booking_id)
        join movie_app.users u on u.id=r.requested_by and u.role='ADMIN' and u.status='ACTIVE'
        where r.id=:'request'::uuid and a.state in ('VERIFIED','ARCHIVED') and p.restore_verified_at is not null
        and (a.state='ARCHIVED' or t.last_business_activity_at=(p.manifest->>'lastBusinessActivityAt')::timestamptz)
    `, { request });
    assert.ok(data, 'Request or verified package is unavailable');
    const packageInfo = JSON.parse(data);
    assert.ok(!packageInfo.fulfilled && uuid.test(packageInfo.id) && keyReference === packageInfo.keyVersion);
    const bytes = await readFile(join(root, packageInfo.id + '.aesgcm'));
    assert.equal(hash(bytes), packageInfo.sha256, 'Archive checksum mismatch');
    const contents = recover(bytes, key, packageInfo.id);
    assert.equal(JSON.parse(contents).booking.id, packageInfo.booking);
    try {
        await writeFile(output, contents, { flag: 'wx', mode: 0o400 });
    } catch (error) {
        if (error.code !== 'EEXIST') throw error;
        assert.deepEqual(await readFile(output), contents, 'Existing retrieval output differs');
    }
    const fulfilled = query('source', `
        with fulfilled as (update movie_app.archive_retrieval_requests r
        set operator_reference=:'operator',fulfilled_at=clock_timestamp(),
            evidence=jsonb_build_object('packageId',:'id','sha256',:'sha','result','READ_ONLY_EXPORTED')
        where r.id=:'request'::uuid and r.fulfilled_at is null and exists (
            select 1 from movie_app.transaction_archive_index a
            join movie_app.archive_packages p on p.id=a.package_id join movie_app.transaction_retention t using(booking_id)
            where a.booking_id=r.booking_id and a.package_id=:'id'::uuid
              and (a.state='ARCHIVED' or t.last_business_activity_at=(p.manifest->>'lastBusinessActivityAt')::timestamptz))
        returning requested_by,booking_id,fulfilled_at<=due_at as timely)
        select timely from fulfilled cross join lateral
          (select movie_app.record_intentional_access(fulfilled.requested_by,fulfilled.booking_id,'DETAIL_EXPORT')) access
    `, { request, id: packageInfo.id, sha: packageInfo.sha256, operator });
    assert.ok(fulfilled === 't' || fulfilled === 'f', 'Retrieval changed during fulfillment');
    return { status: 'FULFILLED', request, withinDeadline: fulfilled === 't' };
}

try {
    const [mode, id, destination] = process.argv.slice(2);
    assert.ok(uuid.test(id ?? '') && operator && keyReference, 'Provide valid operation identity, operator and key version');
    const root = await realpath(process.env.G11_ARCHIVE_ROOT);
    const keyPath = await realpath(process.env.G11_ARCHIVE_KEY_FILE);
    assert.ok(!inside(root, keyPath) && !inside(resolve('.'), keyPath));
    const key = Buffer.from((await readFile(keyPath, 'utf8')).trim(), 'base64');
    assert.equal(key.length, 32);
    assert.ok(mode === 'copy' || mode === 'retrieve', 'Choose copy or retrieve');
    console.log(JSON.stringify(await (mode === 'copy' ? copy(id, root, key) : retrieve(id, destination, root, key)), null, 2));
} catch (error) {
    // PostgreSQL data, request details and operator secrets never go to job logs.
    console.error(error.code === 'ERR_ASSERTION' ? 'Archive eligibility, configuration or integrity validation failed.' : 'Archive operation failed.');
    process.exitCode = 1;
}
