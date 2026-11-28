import { spawn, execFileSync } from 'node:child_process';
import { mkdir, open, readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { prepareTestCafeRuntime } from './testcafe-runtime.mjs';
import {upgradeG3Database} from './g3-test-database-upgrade.mjs';

await prepareTestCafeRuntime();
const { default: createTestCafe } = await import('testcafe');
const root = fileURLToPath(new URL('../../', import.meta.url));
const output = join(root, 'artifacts/g3-e2e');
await mkdir(output, { recursive: true });
const children = [], logs = [];
let cafe;
async function launch(command, args, cwd, env, logName) {
  const log = await open(join(output, logName), 'w'); logs.push(log);
  const child = spawn(command, args, { cwd, env: { ...process.env, ...env }, windowsHide: true, stdio: ['ignore', log.fd, log.fd] });
  child.on('error', error => console.error(error.message)); children.push(child); return child;
}
async function ready(url, child) {
  for (let i=0; i<120; i++) {
    if (child.exitCode !== null) throw new Error(`Service exited; inspect ${output}`);
    try { if ((await fetch(url)).ok) return; } catch { /* startup */ }
    await new Promise(resolve => setTimeout(resolve, 250));
  }
  throw new Error(`Service unavailable: ${url}`);
}
const psql = ['exec', 'movie-ticket-g1-tests', 'psql', '-U', 'g1_tests'];
const command = (database, sql) => execFileSync('docker', [...psql, '-d', database, '-v', 'ON_ERROR_STOP=1', '-tAc', sql], { encoding:'utf8', windowsHide:true }).trim();
try {
  // Fixed disposable container/database only. Never read .env for schema installation.
  if (!command('g1_tests', "select 1 from pg_database where datname='g3_browser_tests'")) command('g1_tests', 'create database g3_browser_tests');
  if (!command('g3_browser_tests', "select 1 from pg_namespace where nspname='movie_app'")) {
    execFileSync('docker', ['exec', '-i', 'movie-ticket-g1-tests', 'psql', '-U', 'g1_tests', '-d', 'g3_browser_tests', '-v', 'ON_ERROR_STOP=1'], {
      input: await readFile(join(root, 'docs/database/current_db.sql')), windowsHide:true, stdio:['pipe','ignore','pipe'],
    });
  }
  if (!command('g3_browser_tests', "select 1 from pg_constraint where conname='settings_finite_effective_at'")) throw new Error('Browser database requires reviewed V6; do not replay installed schemas.');
  upgradeG3Database('g3_browser_tests',sql=>command('g3_browser_tests',sql));
  command('g3_browser_tests', 'create extension if not exists pgcrypto with schema extensions');
  command('g3_browser_tests', "update movie_app.movies set poster_url='http://127.0.0.1:15178/images/chronicles-of-dust.png' where slug like 'g3-browser-film-%'");
  command('g3_browser_tests', `insert into movie_app.seat_layouts(name,description) values ('G3 browser template','Synthetic isolated test template') on conflict(name) do nothing;
    insert into movie_app.seat_layout_positions(seat_layout_id,seat_code,row_label,column_number,position_x,position_y)
      select l.id,'A'||n,'A',n,n,0 from movie_app.seat_layouts l cross join generate_series(1,2) n
      where l.name='G3 browser template' and not exists(select 1 from movie_app.seat_layout_positions p where p.seat_layout_id=l.id and p.seat_code='A'||n)`);
  command('g3_browser_tests',await readFile(join(root,'tests/test-data/g3-venue-lock.sql'),'utf8'));
  command('g3_browser_tests', `insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
    values ('g3-browser-admin@example.test',extensions.crypt('G3BrowserTests2026!',extensions.gen_salt('bf')),'G3 Browser Admin','ADMIN','ACTIVE',now())
    on conflict(email) do update set password_hash=excluded.password_hash,status='ACTIVE',email_verified_at=now()`);
  const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME,'bin/java.exe') : 'java';
  const backend = await launch(java, ['-jar','target/demo-0.0.1-SNAPSHOT.jar','--spring.profiles.active=test',
    '--server.address=127.0.0.1','--server.port=18085','--identity.frontend-url=http://127.0.0.1:15178'], join(root,'backend'), {
      TEST_DB_URL:'jdbc:postgresql://127.0.0.1:15433/g3_browser_tests', TEST_DB_USER:'g1_tests', TEST_DB_PASSWORD:'g1_tests_local_only',
    }, 'backend.log');
  await ready('http://127.0.0.1:18085/api/v1/health',backend);
  const vite = fileURLToPath(new URL('../../bin/vite.js',import.meta.resolve('vite')));
  const frontend = await launch(process.execPath,[vite,'--host','127.0.0.1','--port','15178','--strictPort'],join(root,'frontend'),{
    BACKEND_PROXY_URL:'http://127.0.0.1:18085', VITE_IDENTITY_API_URL:'', VITE_GOOGLE_AUTH_URL:'',
  },'frontend.log');
  await ready('http://127.0.0.1:15178/',frontend);
  process.env.FRONTEND_URL='http://127.0.0.1:15178';
  cafe=await createTestCafe('127.0.0.1');
  const failures=await cafe.createRunner().src(join(root,'tests/e2e/testcafe/g3-live.test.js'))
    .browsers(process.env.PAGE_TEST_BROWSER || 'chrome:headless').reporter([{name:'spec'},{name:'json',output:join(output,'testcafe-results.json')}])
    .screenshots({path:output,takeOnFails:true}).run({disableNativeAutomation:true,browserInitTimeout:30000});
  process.exitCode=failures?1:0;
} catch(error) { console.error(error); process.exitCode=1; }
finally { if(cafe)await cafe.close(); for(const child of children.reverse())child.kill(); for(const log of logs)await log.close(); }
