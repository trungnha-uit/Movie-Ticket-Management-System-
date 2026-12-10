import assert from 'node:assert/strict';
import { execFileSync, spawn } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { mkdir, open, readFile, writeFile } from 'node:fs/promises';
import { availableParallelism, totalmem } from 'node:os';
import { join } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../../', import.meta.url));
const output = join(root, 'artifacts/g11-load');
const database = 'g11_load_tests';
const base = 'http://127.0.0.1:18091/api/v1';
const count = 50;
const rounds = 10;
const run = randomUUID();
const password = 'G5BrowserTests2026!';
const psql = ['movie-ticket-g1-tests', 'psql', '-X', '-U', 'g1_tests', '-v', 'ON_ERROR_STOP=1'];
function sql(statement, db = database) {
    return execFileSync('docker', ['exec', ...psql, '-d', db, '-tAc', statement], {
        encoding: 'utf8', windowsHide: true,
    }).trim();
}

async function request(path, session, options = {}) {
    const response = await fetch(base + path, {
        signal: AbortSignal.timeout(30000),
        ...options,
        headers: { ...(session.cookie ? { Cookie: session.cookie } : {}), ...options.headers },
    });
    const cookie = response.headers.getSetCookie().filter(value => value.startsWith('JSESSIONID=')).at(-1);
    if (cookie) session.cookie = cookie.split(';', 1)[0];
    assert.ok(response.ok, `${options.method ?? 'GET'} ${path} returned ${response.status}`);
    return response.json();
}

async function command(path, session, body, key) {
    return request(path, session, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-CSRF-TOKEN': session.csrf, ...(key ? { 'Idempotency-Key': key } : {}) },
        body: JSON.stringify(body),
    });
}

function distribution(values) {
    const sorted = [...values].sort((a, b) => a - b);
    const p = fraction => Math.round(sorted[Math.ceil(fraction * sorted.length) - 1]);
    return { samples: sorted.length, p50Ms: p(.5), p95Ms: p(.95), p99Ms: p(.99), maxMs: p(1) };
}

async function timed(samples, action) {
    const start = performance.now();
    try { return await action(); }
    finally { samples.push(performance.now() - start); }
}

await mkdir(output, { recursive: true });
const log = await open(join(output, 'backend.log'), 'w');
const evidence = {
    run, database, sessions: count, rounds, seatsPerHold: 2, inventorySeats: count * 2,
    backendPoolMax: 10, hostThreads: availableParallelism(), hostMemoryBytes: totalmem(),
    build: execFileSync('git', ['rev-parse', 'HEAD'], { cwd: root, encoding: 'utf8' }).trim(),
};
let backend;
try {
    if (!sql(`select 1 from pg_database where datname='${database}'`, 'g1_tests')) {
        sql(`create database ${database}`, 'g1_tests');
    }
    if (!sql("select to_regnamespace('movie_app')")) {
        execFileSync('docker', ['exec', '-i', ...psql, '-d', database], {
            input: await readFile(join(root, 'docs/database/current_db.sql')), windowsHide: true,
            stdio: ['pipe', 'ignore', 'pipe'],
        });
    }
    sql('create extension if not exists pgcrypto with schema extensions');
    const fixture = (await readFile(join(root, 'tests/test-data/g5-browser-seed.sql'), 'utf8'))
        .replaceAll('g5_browser_tests', database).replaceAll('__RUN__', run)
        .replace('FOR n IN 1..4 LOOP', `FOR n IN 1..${count * 2} LOOP`);
    sql(fixture);
    sql(`insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
        select 'g11-${run}-'||n||'@example.test',password_hash,'Load Customer '||n,'CUSTOMER','ACTIVE',now()
        from movie_app.users cross join generate_series(0,${count - 1}) n where email='g5-customer-${run}@example.test'`);
    const screening = sql(`select s.id from movie_app.showtimes s join movie_app.movies m on m.id=s.movie_id
        where m.slug='g5-${run}' order by s.starts_at limit 1`);
    evidence.postgresVersion = sql('show server_version');
    evidence.postgresMaxConnections = Number(sql('show max_connections'));

    const java = join(process.env.JAVA_HOME || 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot', 'bin/java.exe');
    backend = spawn(java, ['-jar', 'target/demo-0.0.1-SNAPSHOT.jar', '--spring.profiles.active=test',
        '--server.address=127.0.0.1', '--server.port=18091', '--spring.datasource.hikari.maximum-pool-size=10',
        '--payment.fake.enabled=false', '--payment.sepay.enabled=false', '--payment.paypal.enabled=false'],
    { cwd: join(root, 'backend'), windowsHide: true, stdio: ['ignore', log.fd, log.fd], env: {
        ...process.env, TEST_DB_URL: `jdbc:postgresql://127.0.0.1:15433/${database}`,
        TEST_DB_USER: 'g1_tests', TEST_DB_PASSWORD: 'g1_tests_local_only',
    } });
    let ready = false;
    for (let i = 0; i < 180 && backend.exitCode === null; i++) {
        try { ready = (await fetch(base + '/health', { signal: AbortSignal.timeout(1000) })).ok; } catch { /* startup */ }
        if (ready) break;
        await delay(250);
    }
    assert.ok(ready, 'Local test backend failed to start');

    const sessions = Array.from({ length: count }, (_, index) => ({ email: `g11-${run}-${index}@example.test` }));
    for (let offset = 0; offset < count; offset += 10) {
        await Promise.all(sessions.slice(offset, offset + 10).map(async session => {
            session.csrf = (await request('/identity/csrf', session)).token;
            await command('/identity/login', session, { email: session.email, password });
            session.csrf = (await request('/identity/csrf', session)).token;
        }));
    }
    assert.equal(new Set(sessions.map(session => session.cookie)).size, count);
    assert.ok(sessions.every(session => session.cookie?.startsWith('JSESSIONID=') && session.csrf));
    const path = '/showtimes/' + screening + '/seats';
    const availability = [];
    const holds = [];
    const errors = [];
    const seatMap = await request(path, sessions[0]);
    assert.equal(seatMap.seats.length, count * 2);
    evidence.startedAt = new Date().toISOString();

    async function wave(operation) {
        const results = await Promise.allSettled(sessions.map(operation));
        results.forEach(result => { if (result.status === 'rejected') errors.push(result.reason.message); });
        return results;
    }
    for (let round = 0; round < rounds; round++) {
        await wave(session => timed(availability, () => request(path, session)));
    }
    const allocations = await wave((session, index) => timed(holds, async () => {
        const seatIds = seatMap.seats.slice(index * 2, index * 2 + 2).map(seat => seat.id);
        const key = randomUUID();
        const created = await command('/bookings/holds', session, { showtimeId: screening, seatIds }, key);
        assert.deepEqual([...created.hold.seatIds].sort(), seatIds.sort());
        return created.hold.id;
    }));
    evidence.finishedAt = new Date().toISOString();
    evidence.availability = distribution(availability);
    evidence.holds = distribution(holds);
    evidence.errorCount = errors.length;
    evidence.errorRate = errors.length / (availability.length + holds.length);
    evidence.errors = errors;
    evidence.databaseState = JSON.parse(sql(`select json_build_object(
        'bookings', count(*), 'owners', count(distinct customer_id), 'consistent', bool_and(
        b.status='HELD' and b.seat_count=2 and
        (select count(*) from movie_app.booking_seats bs where bs.booking_id=b.id)=2 and
        (select count(*) from movie_app.showtime_seats ss where ss.booking_id=b.id and ss.state='HELD')=2))
        from movie_app.bookings b where showtime_id='${screening}'`));
    assert.equal(errors.length, 0);
    assert.equal(new Set(allocations.map(result => result.value)).size, count);
    assert.deepEqual(evidence.databaseState, { bookings: count, owners: count, consistent: true });
    assert.ok(evidence.availability.p95Ms <= 2000, 'Availability p95 exceeded 2000 ms');
    evidence.status = 'PASS';
    console.log(JSON.stringify(evidence, null, 2));
} catch (failure) {
    evidence.status = 'FAIL';
    evidence.failure = failure.message;
    throw failure;
} finally {
    backend?.kill();
    await log.close();
    await writeFile(join(output, 'results.json'), JSON.stringify(evidence, null, 2) + '\n');
}
