import { spawn, execFileSync } from 'node:child_process';
import { mkdir, open, readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { prepareTestCafeRuntime } from './testcafe-runtime.mjs';
import {upgradeG4Database} from './g4-test-database-upgrade.mjs';

await prepareTestCafeRuntime();
const { default: createTestCafe } = await import('testcafe');
const root = fileURLToPath(new URL('../../', import.meta.url));
const output = join(root, 'artifacts/g4-e2e');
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
  if (!command('g1_tests', "select 1 from pg_database where datname='g4_browser_tests'")) command('g1_tests', 'create database g4_browser_tests');
  if (!command('g4_browser_tests', "select 1 from pg_namespace where nspname='movie_app'")) {
    execFileSync('docker', ['exec', '-i', 'movie-ticket-g1-tests', 'psql', '-U', 'g1_tests', '-d', 'g4_browser_tests', '-v', 'ON_ERROR_STOP=1'], {
      input: await readFile(join(root, 'docs/database/current_db.sql')), windowsHide:true, stdio:['pipe','ignore','pipe'],
    });
  }
  if (!command('g4_browser_tests', "select 1 from pg_constraint where conname='settings_finite_effective_at'")) throw new Error('Browser database requires reviewed V6; do not replay installed schemas.');
  upgradeG4Database('g4_browser_tests',sql=>command('g4_browser_tests',sql));
  command('g4_browser_tests', 'create extension if not exists pgcrypto with schema extensions');
  command('g4_browser_tests',await readFile(join(root,'tests/test-data/g4-browser-seed.sql'),'utf8'));
  const publicRun=(await import('node:crypto')).randomUUID();
  command('g4_browser_tests',(await readFile(join(root,'tests/test-data/g4-public-browser-seed.sql'),'utf8')).replaceAll('__RUN__',publicRun));
  process.env.G4_PUBLIC_SLUG='g4-public-'+publicRun;
  command('g4_browser_tests', `insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
    values ('g4-browser-admin@example.test',extensions.crypt('G4BrowserTests2026!',extensions.gen_salt('bf')),'G4 Browser Admin','ADMIN','ACTIVE',now())
    on conflict(email) do update set password_hash=excluded.password_hash,status='ACTIVE',email_verified_at=now()`);
  const java = join(process.env.JAVA_HOME || 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot','bin/java.exe');
  const backend = await launch(java, ['-jar','target/demo-0.0.1-SNAPSHOT.jar','--spring.profiles.active=test',
    '--server.address=127.0.0.1','--server.port=18087','--identity.frontend-url=http://127.0.0.1:15180'], join(root,'backend'), {
      TEST_DB_URL:'jdbc:postgresql://127.0.0.1:15433/g4_browser_tests', TEST_DB_USER:'g1_tests', TEST_DB_PASSWORD:'g1_tests_local_only',
    }, 'backend.log');
  await ready('http://127.0.0.1:18087/api/v1/health',backend);
  const vite = fileURLToPath(new URL('../../bin/vite.js',import.meta.resolve('vite')));
  const frontend = await launch(process.execPath,[vite,'--host','127.0.0.1','--port','15180','--strictPort'],join(root,'frontend'),{
    BACKEND_PROXY_URL:'http://127.0.0.1:18087', VITE_IDENTITY_API_URL:'', VITE_GOOGLE_AUTH_URL:'',
  },'frontend.log');
  await ready('http://127.0.0.1:15180/',frontend);
  process.env.FRONTEND_URL='http://127.0.0.1:15180';
  cafe=await createTestCafe('127.0.0.1');
  const failures=await cafe.createRunner().src(join(root,'tests/e2e/testcafe/g4-live.test.js'))
    .browsers(process.env.PAGE_TEST_BROWSER || 'chrome:headless').reporter([{name:'spec'},{name:'json',output:join(output,'testcafe-results.json')}])
    .screenshots({path:output,takeOnFails:true}).run({disableNativeAutomation:true,browserInitTimeout:30000});
  exitStatus=failures?1:0;
} catch(error) { console.error(error); exitStatus=1; }
finally { if(cafe)await cafe.close(); for(const child of children.reverse())child.kill(); for(const log of logs)await log.close(); }
process.exit(exitStatus);
