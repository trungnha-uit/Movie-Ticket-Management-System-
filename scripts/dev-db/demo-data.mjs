import { spawnSync } from 'node:child_process';
import { createCipheriv, createHash, randomBytes } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';
import { setTimeout } from 'node:timers/promises';

const cwd = fileURLToPath(new URL('../../', import.meta.url));
const compose = ['compose', '-f', 'compose.dev-db.yaml', 'exec', '-T'];

function docker(args, input) {
  const result = spawnSync('docker', [...compose, ...args], { cwd, input, encoding: 'utf8', maxBuffer: 8 * 1024 * 1024 });
  if (result.error) throw result.error;
  if (result.status !== 0) throw new Error(result.stderr.trim().split(/\r?\n/, 1)[0] || 'Docker command failed. Start the local stack with npm run dev:backend.');
  return result.stdout.trim();
}

function sql(input) {
  return docker(['postgres', 'psql', '-XqAt', '-v', 'ON_ERROR_STOP=1', '-U', 'movie_ticket_dev', '-d', 'movie_ticket_dev', '-f', '-'], input);
}

function issueQr(key, version) {
  const token = randomBytes(32).toString('base64url');
  const iv = randomBytes(12);
  const cipher = createCipheriv('aes-256-gcm', key, iv);
  cipher.setAAD(Buffer.from(version));
  const ciphertext = Buffer.concat([iv, cipher.update(token, 'utf8'), cipher.final(), cipher.getAuthTag()]);
  return { hash: createHash('sha256').update(token).digest('hex'), ciphertext: ciphertext.toString('hex'), version };
}

try {
  const { values } = parseArgs({ options: { from: { type: 'string' }, days: { type: 'string' }, help: { type: 'boolean' } } });
  if (values.help) {
    console.log('npm run dev:demo-data -- [--from YYYY-MM-DD] [--days 1-14]');
    console.log('Creates daily showtimes from tomorrow for five Vietnam calendar days and one ticket for immediate check-in.');
  } else {
    const days = Number(values.days ?? '5');
    const from = values.from ?? new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' }).format(Date.now() + 86_400_000);
    const firstDay = new Date(from + 'T00:00:00Z');
    if (!/^\d{4}-\d{2}-\d{2}$/.test(from) || !Number.isFinite(+firstDay) || firstDay.toISOString().slice(0, 10) !== from) {
      throw new Error('Use --from YYYY-MM-DD with an existing date.');
    }
    if (!Number.isInteger(days) || days < 1 || days > 14) throw new Error('Use --days with a whole number from 1 to 14.');

    const profiles = docker(['backend', 'printenv', 'SPRING_PROFILES_ACTIVE']).split(',').map(profile => profile.trim());
    if (!profiles.includes('local') || profiles.includes('prod')) throw new Error('Start the Docker backend with the local profile.');
    const version = docker(['backend', 'printenv', 'TICKETS_QR_ACTIVE_VERSION']);
    const keys = docker(['backend', 'printenv', 'TICKET_QR_KEYS']);
    let key;
    try { key = Buffer.from(JSON.parse(keys)[version], 'base64'); } catch { /* Report configuration without printing the keys. */ }
    if (!version || key?.length !== 32) throw new Error('Configure TICKET_QR_KEYS and TICKETS_QR_ACTIVE_VERSION for the local backend.');

    const encoded = Buffer.from(JSON.stringify(issueQr(key, version))).toString('base64');
    const fixture = readFileSync(new URL('./demo-data.sql', import.meta.url), 'utf8');
    const result = JSON.parse(sql(fixture.replace('__FROM__', from).replace('__DAYS__', String(days)).replace('__CODE__', encoded)));
    await setTimeout(result.waitMs);
    console.log(`Demo ${from} for ${days} day(s): ${result.daily} scheduled showtime(s).`);
    console.log(result.created ? 'Created one immediate check-in ticket.' : 'Reused the existing immediate check-in ticket.');
    console.log(`Staff check-in: http://localhost:5173/staff/checkin?showtime=${result.checkin}`);
    console.log('Open My Tickets with customer@movie-ticket.test to retrieve the demo QR.');
  }
} catch (error) {
  console.error(error instanceof Error ? error.message : 'Demo data could not be created.');
  process.exitCode = 1;
}
