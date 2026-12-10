import assert from 'node:assert/strict';
import { execFileSync, spawn } from 'node:child_process';
import { open, readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';

const proof = JSON.parse(await readFile('artifacts/g11-backup/drill.json', 'utf8'));
assert.equal(proof.status, 'PASS');
assert.match(proof.recoveryTarget, /^g11_[a-f0-9]{12}_verify$/);
const database = proof.recoveryTarget;
const sql = statement => execFileSync('docker', ['exec', 'movie-ticket-g1-tests', 'psql', '-X', '-qAt',
    '-U', 'g1_tests', '-d', database, '-v', 'ON_ERROR_STOP=1', '-c', statement], { encoding: 'utf8', windowsHide: true }).trim();
const fingerprint = () => sql(`select jsonb_build_object(
    'bookings',(select md5(string_agg(to_jsonb(b)::text,'' order by id)) from movie_app.bookings b),
    'attempts',(select count(*) from movie_app.payment_attempts),
    'admissions',(select count(*) from movie_app.ticket_validation_logs),
    'refunds',(select count(*) from movie_app.refund_requests))`);
const before = fingerprint();
const java = join(process.env.JAVA_HOME || 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot', 'bin/java.exe');
const log = await open('artifacts/g11-backup/recovery-backend.log', 'w');
const child = spawn(java, ['-jar', 'target/demo-0.0.1-SNAPSHOT.jar', '--spring.profiles.active=test,recovery',
    '--server.address=127.0.0.1', '--server.port=18092'], {
    cwd: 'backend', windowsHide: true, stdio: ['ignore', log.fd, log.fd],
    env: { ...process.env, TEST_DB_URL: `jdbc:postgresql://127.0.0.1:15433/${database}`,
        TEST_DB_USER: 'g1_tests', TEST_DB_PASSWORD: 'g1_tests_local_only' },
});
const start = performance.now();
const origin = 'http://127.0.0.1:18092';
const request = (path, options) => fetch(origin + path, { signal: AbortSignal.timeout(5000), ...options });
try {
    let ready = false;
    for (let i = 0; i < 180 && child.exitCode === null; i++) {
        try { ready = (await request('/api/v1/health')).ok; } catch { /* startup */ }
        if (ready) break;
        await delay(250);
    }
    assert.ok(ready, 'Recovery backend did not start');
    const publicResponse = await request('/api/v1/booking/settings');
    assert.equal(publicResponse.status, 200);
    assert.ok((await publicResponse.json()).maxSeats > 0);
    const id = proof.archive.booking;
    const paths = [
        '/api/v1/bookings/holds',
        `/api/v1/bookings/${id}/payment-attempts`,
        '/api/v1/payments/webhooks/sepay',
        `/api/v1/staff/bookings/${id}/admission`,
        `/api/v1/admin/refund-requests/${id}/decision`,
        '/api/v1/identity/register',
    ];
    for (const path of paths) {
        const response = await request(path, { method: 'POST' });
        assert.equal(response.status, 503);
        assert.equal((await response.json()).code, 'RECOVERY_READ_ONLY');
    }
    const oauth = await request('/login/oauth2/code/google', { redirect: 'manual' });
    assert.equal(oauth.status, 503);
    assert.equal(fingerprint(), before);
    const result = { status: 'PASS', database, blockedRoutes: paths.length + 1,
        startedAndCheckedMs: Math.round(performance.now() - start), databaseStateMatching: true };
    await writeFile('artifacts/g11-backup/recovery-http.json', JSON.stringify(result, null, 2) + '\n');
    console.log(JSON.stringify(result, null, 2));
} finally {
    child.kill();
    await log.close();
}
