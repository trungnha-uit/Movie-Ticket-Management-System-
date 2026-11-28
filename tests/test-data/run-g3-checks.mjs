import {execFileSync,spawnSync} from 'node:child_process';
import {mkdirSync,openSync,closeSync} from 'node:fs';
import {join} from 'node:path';

// The only writable database is the explicitly named disposable loopback database.
const docker = (sql) => execFileSync('docker',['exec','movie-ticket-g1-tests','psql','-U','g1_tests','-d','g1_tests','-v','ON_ERROR_STOP=1','-tAc',sql],{encoding:'utf8',windowsHide:true}).trim();
if (!docker("select 1 from pg_database where datname='g3_tests'")) docker('create database g3_tests');
mkdirSync('artifacts/g3-e2e',{recursive:true});
const log=openSync('artifacts/g3-e2e/maven.log','w');
const env={...process.env,G3_TEST_DB_URL:'jdbc:postgresql://127.0.0.1:15433/g3_tests'};
env.JAVA_HOME ||= 'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot';
const result=spawnSync('cmd.exe',['/d','/c','mvnw.cmd','-B','-ntp','-Dtest=G3IntegrationTests,AdminMoviesTests,AdminMoviesSecurityTests','package'],{cwd:join(process.cwd(),'backend'),env,stdio:['ignore',log,log],windowsHide:true});
closeSync(log);
if(result.status!==0) throw new Error('G3 backend checks failed; inspect artifacts/g3-e2e/maven.log');
console.log('PASS G3 native PostgreSQL/backend checks and backend package');
if(!process.argv.includes('--backend-only')) {
 const browser=spawnSync(process.execPath,['tests/test-data/run-g3-e2e.mjs'],{env,stdio:'inherit',windowsHide:true});
 process.exitCode=browser.status ?? 1;
}
