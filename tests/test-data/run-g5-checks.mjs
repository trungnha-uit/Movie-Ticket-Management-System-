import {execFileSync,spawnSync} from 'node:child_process';
import {mkdirSync,openSync,closeSync,readFileSync} from 'node:fs';
import {join} from 'node:path';


if(process.argv.includes('--ui-regression')) {
 mkdirSync('artifacts/g5-e2e',{recursive:true});
 const log=openSync('artifacts/g5-e2e/ui-regression.log','w');
 const ui=spawnSync(process.execPath,['tests/test-data/run-page-recovery-e2e.mjs'],{
  env:{...process.env,PAGE_TEST_SUITES:'page-recovery,admin-movies,admin-dashboard,public-showtimes',PAGE_TEST_NAME:'',PAGE_TEST_REPORT:join(process.cwd(),'artifacts/g5-e2e/ui-results.json')},stdio:['ignore',log,log],windowsHide:true,
 });
 closeSync(log);
 const output=readFileSync('artifacts/g5-e2e/ui-regression.log','utf8');
 console.log(output.split(/\r?\n/).filter(line=>/passed|failed|AssertionError|^ [âˆšÃ—]/u.test(line)).join('\n'));
 if(ui.status!==0)console.error('Inspect artifacts/g5-e2e/ui-regression.log and UI screenshots.');
 process.exit(ui.status??1);
}

// The only writable database is the explicitly named disposable loopback database.
const docker = (sql) => execFileSync('docker',['exec','movie-ticket-g1-tests','psql','-U','g1_tests','-d','g1_tests','-v','ON_ERROR_STOP=1','-tAc',sql],{encoding:'utf8',windowsHide:true}).trim();
if (!docker("select 1 from pg_database where datname='g5_tests'")) docker('create database g5_tests');
mkdirSync('artifacts/g5-e2e',{recursive:true});
const regression=process.argv.includes('--unit-regression');

const log=openSync(`artifacts/g5-e2e/${regression?'unit-regression':'maven'}.log`,'w');
const env={...process.env,G5_TEST_DB_URL:'jdbc:postgresql://127.0.0.1:15433/g5_tests'};
env.JAVA_HOME ||= 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot';
const selection=regression?'*Tests,!DemoApplicationTests,!*IntegrationTests,!*PersistenceTests':'G5IntegrationTests';
const result=spawnSync('cmd.exe',['/d','/c','mvnw.cmd','-B','-ntp',`-Dtest=${selection}`,'package'],{cwd:join(process.cwd(),'backend'),env,stdio:['ignore',log,log],windowsHide:true});
closeSync(log);
if(result.status!==0) throw new Error('G5 backend checks failed; inspect artifacts/g5-e2e/maven.log');
console.log(regression?'PASS backend unit/security regression and package':'PASS G5 native PostgreSQL/backend checks and backend package');
