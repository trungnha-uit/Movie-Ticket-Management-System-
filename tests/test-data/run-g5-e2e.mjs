import { spawn, execFileSync } from 'node:child_process';
import { mkdir, open, readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { prepareTestCafeRuntime } from './testcafe-runtime.mjs';


await prepareTestCafeRuntime();
const { default: createTestCafe } = await import('testcafe');
const root = fileURLToPath(new URL('../../', import.meta.url));
const output = join(root, 'artifacts/g5-e2e');
await mkdir(output, { recursive: true });
const children = [], logs = [];
let cafe, exitStatus=1;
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
  if (!command('g1_tests', "select 1 from pg_database where datname='g5_browser_tests'")) command('g1_tests', 'create database g5_browser_tests');
  if (!command('g5_browser_tests', "select 1 from pg_namespace where nspname='movie_app'")) {
    execFileSync('docker', ['exec', '-i', 'movie-ticket-g1-tests', 'psql', '-U', 'g1_tests', '-d', 'g5_browser_tests', '-v', 'ON_ERROR_STOP=1'], {
      input: await readFile(join(root, 'docs/database/current_db.sql')), windowsHide:true, stdio:['pipe','ignore','pipe'],
    });
  }
  if (!command('g5_browser_tests', "select 1 from pg_constraint where conname='settings_finite_effective_at'")) throw new Error('Browser database requires reviewed V6; do not replay installed schemas.');
  command('g5_browser_tests', 'create extension if not exists pgcrypto with schema extensions');
  if (!command('g5_browser_tests', "select to_regclass('movie_app.booking_screening_revisions')")) throw new Error('G5 browser DB requires reviewed V11; never replay migrations.');
  const run=(await import('node:crypto')).randomUUID();
  command('g5_browser_tests',(await readFile(join(root,'tests/test-data/g5-browser-seed.sql'),'utf8')).replaceAll('__RUN__',run));
  process.env.G5_CUSTOMER_EMAIL='g5-customer-'+run+'@example.test';
  process.env.G5_SHOWTIMES=command('g5_browser_tests',`select string_agg(s.id::text,',' order by starts_at) from movie_app.showtimes s join movie_app.movies m on m.id=s.movie_id where m.slug='g5-${run}'`);
  const java = join(process.env.JAVA_HOME || 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot','bin/java.exe');
  const backend = await launch(java, ['-jar','target/demo-0.0.1-SNAPSHOT.jar','--spring.profiles.active=test',
    '--server.address=127.0.0.1','--server.port=18087','--identity.frontend-url=http://127.0.0.1:15180'], join(root,'backend'), {
      TEST_DB_URL:'jdbc:postgresql://127.0.0.1:15433/g5_browser_tests', TEST_DB_USER:'g1_tests', TEST_DB_PASSWORD:'g1_tests_local_only',
    }, 'backend.log');
  await ready('http://127.0.0.1:18087/api/v1/health',backend);
  const vite = fileURLToPath(new URL('../../bin/vite.js',import.meta.resolve('vite')));
  const frontend = await launch(process.execPath,[vite,'--host','127.0.0.1','--port','15180','--strictPort'],join(root,'frontend'),{
    BACKEND_PROXY_URL:'http://127.0.0.1:18087', VITE_IDENTITY_API_URL:'', VITE_GOOGLE_AUTH_URL:'',
  },'frontend.log');
  await ready('http://127.0.0.1:15180/',frontend);
  process.env.FRONTEND_URL='http://127.0.0.1:15180';
  cafe=await createTestCafe('127.0.0.1');
  const failures=await cafe.createRunner().src(join(root,'tests/e2e/testcafe/g5-live.test.js'))
    .browsers(process.env.PAGE_TEST_BROWSER || 'chrome:headless').reporter([{name:'spec'},{name:'json',output:join(output,'testcafe-results.json')}])
    .screenshots({path:output,takeOnFails:true}).run({disableNativeAutomation:true,browserInitTimeout:30000});
  if(!failures){
   const state=command('g5_browser_tests',`select json_build_object('bookings',count(*),'held',count(*) filter(where b.status='HELD'),'cancelled',count(*) filter(where b.status='CANCELLED'),'consistent',bool_and((b.status='HELD' and b.seat_count=(select count(*) from movie_app.showtime_seats ss where ss.booking_id=b.id and ss.state='HELD')) or (b.status='CANCELLED' and not exists(select 1 from movie_app.showtime_seats ss where ss.booking_id=b.id)))) from movie_app.bookings b join movie_app.showtimes s on s.id=b.showtime_id join movie_app.movies m on m.id=s.movie_id where m.slug='g5-${run}'`);
   const evidence=JSON.parse(state);
   await writeFile(join(output,'database-final-state.json'),JSON.stringify({run,...evidence},null,2));
   if(evidence.bookings!==4||evidence.held!==3||evidence.cancelled!==1||!evidence.consistent)throw new Error('Unexpected final native DB state; inspect database-final-state.json');
   console.log('PASS final native DB state: four original Bookings, three HELD, one CANCELLED; all allocations consistent.');
  }
  exitStatus=failures?1:0;
} catch(error) { console.error(error); exitStatus=1; }
finally { if(cafe)await cafe.close(); for(const child of children.reverse())child.kill(); for(const log of logs)await log.close(); }
process.exit(exitStatus);
