import {execFileSync,spawnSync} from 'node:child_process';
import {mkdirSync,openSync,closeSync,readFileSync} from 'node:fs';
import {join} from 'node:path';
import {upgradeG4Database} from './g4-test-database-upgrade.mjs';

if(process.argv.includes('--ui-regression')) {
 mkdirSync('artifacts/g4-e2e',{recursive:true});
 const log=openSync('artifacts/g4-e2e/ui-regression.log','w');
 const ui=spawnSync(process.execPath,['tests/test-data/run-page-recovery-e2e.mjs'],{
  env:{...process.env,PAGE_TEST_SUITES:'page-recovery,admin-movies,admin-dashboard,public-showtimes',PAGE_TEST_NAME:'',PAGE_TEST_REPORT:join(process.cwd(),'artifacts/g4-e2e/ui-results.json')},stdio:['ignore',log,log],windowsHide:true,
 });
 closeSync(log);
 const output=readFileSync('artifacts/g4-e2e/ui-regression.log','utf8');
 console.log(output.split(/\r?\n/).filter(line=>/passed|failed|AssertionError|^ [√×]/u.test(line)).join('\n'));
 if(ui.status!==0)console.error('Inspect artifacts/g4-e2e/ui-regression.log and UI screenshots.');
 process.exit(ui.status??1);
}

// The only writable database is the explicitly named disposable loopback database.
const docker = (sql) => execFileSync('docker',['exec','movie-ticket-g1-tests','psql','-U','g1_tests','-d','g1_tests','-v','ON_ERROR_STOP=1','-tAc',sql],{encoding:'utf8',windowsHide:true}).trim();
if (!docker("select 1 from pg_database where datname='g4_tests'")) docker('create database g4_tests');
mkdirSync('artifacts/g4-e2e',{recursive:true});
const regression=process.argv.includes('--unit-regression');
if(!regression)upgradeG4Database('g4_tests',sql=>execFileSync('docker',['exec','movie-ticket-g1-tests','psql','-U','g1_tests','-d','g4_tests','-v','ON_ERROR_STOP=1','-tAc',sql],{encoding:'utf8',windowsHide:true}).trim());
const log=openSync(`artifacts/g4-e2e/${regression?'unit-regression':'maven'}.log`,'w');
const env={...process.env,G4_TEST_DB_URL:'jdbc:postgresql://127.0.0.1:15433/g4_tests'};
env.JAVA_HOME ||= 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot';
const selection=regression?'*Tests,!DemoApplicationTests,!*IntegrationTests,!*PersistenceTests':'G4IntegrationTests,G4PersistenceTests,AdminBookingsTests';
const result=spawnSync('cmd.exe',['/d','/c','mvnw.cmd','-B','-ntp',`-Dtest=${selection}`,'package'],{cwd:join(process.cwd(),'backend'),env,stdio:['ignore',log,log],windowsHide:true});
closeSync(log);
if(result.status!==0) throw new Error('G4 backend checks failed; inspect artifacts/g4-e2e/maven.log');
console.log(regression?'PASS backend unit/security regression and package':'PASS G4 native PostgreSQL/backend checks and backend package');
if(!regression&&!process.argv.includes('--backend-only')) {
 const browser=spawnSync(process.execPath,['tests/test-data/run-g4-e2e.mjs'],{env,stdio:'inherit',windowsHide:true});
 process.exitCode=browser.status ?? 1;
}
