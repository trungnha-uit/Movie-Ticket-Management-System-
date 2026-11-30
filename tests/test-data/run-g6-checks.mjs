import {execFileSync,spawnSync} from 'node:child_process';
import {mkdirSync,openSync,closeSync} from 'node:fs';
import {join} from 'node:path';

// Fixed disposable database only. Never loads repository .env into the runner.
const sql=q=>execFileSync('docker',['exec','movie-ticket-g1-tests','psql','-U','g1_tests','-d','g1_tests','-v','ON_ERROR_STOP=1','-tAc',q],{encoding:'utf8',windowsHide:true}).trim();
if(!sql("select 1 from pg_database where datname='g6_tests'"))sql('create database g6_tests');
mkdirSync('artifacts/g6-e2e',{recursive:true});
const log=openSync(`artifacts/g6-e2e/${process.argv.includes('--unit-regression')?'unit-regression':'maven'}.log`,'w');
const result=spawnSync('cmd.exe',['/d','/c','mvnw.cmd','-B','-ntp',`-Dtest=${process.argv.includes('--unit-regression')?'*Tests,!DemoApplicationTests,!*IntegrationTests,!*PersistenceTests':'G6IntegrationTests,PaymentProvidersTests'}`,process.argv.includes('--unit-regression')?'test':'package'],{
 cwd:join(process.cwd(),'backend'),env:{...process.env,JAVA_HOME:process.env.JAVA_HOME||'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot',G6_TEST_DB_URL:'jdbc:postgresql://127.0.0.1:15433/g6_tests'},stdio:['ignore',log,log],windowsHide:true});
closeSync(log);
if(result.status!==0)throw new Error('G6 checks failed: artifacts/g6-e2e/maven.log');
console.log(process.argv.includes('--unit-regression')?'PASS backend unit/security regression':'PASS G6 checks and backend package');
