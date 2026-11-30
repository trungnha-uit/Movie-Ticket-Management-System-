import {execFileSync} from 'node:child_process';
import {readFileSync,writeFileSync,mkdirSync,mkdtempSync,existsSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join,resolve} from 'node:path';
import {createHash,randomBytes,createCipheriv,createDecipheriv} from 'node:crypto';

// Native backup and fixed disposable rehearsal only. Live DDL is delivered via the Supabase migration tool.
process.loadEnvFile('.env');
const PROJECT='leucrucxpewlycahddvt',container='movie-ticket-g1-tests',database='g6_live_restore';
const output=resolve('artifacts/supabase-g6-upgrade');mkdirSync(output,{recursive:true});
if(!(process.env.POSTGRES_USER||'').includes(PROJECT)&&!(process.env.POSTGRES_HOST||'').includes(PROJECT))throw new Error('Configured connection is not the inspected Supabase project');
const remote={...process.env,PGHOST:process.env.POSTGRES_HOST,PGPORT:process.env.POSTGRES_PORT,
 PGUSER:process.env.POSTGRES_USER,PGPASSWORD:process.env.POSTGRES_PASSWORD,PGDATABASE:process.env.POSTGRES,
 PGSSLMODE:'require',PGCONNECT_TIMEOUT:'15',PGAPPNAME:'g6_native_readonly_backup'};
const environment=['PGHOST','PGPORT','PGUSER','PGPASSWORD','PGDATABASE','PGSSLMODE','PGCONNECT_TIMEOUT','PGAPPNAME'].flatMap(k=>['-e',k]);
const call=(args,options={})=>execFileSync('docker',args,{windowsHide:true,maxBuffer:64*1024*1024,...options});
const local=(sql)=>call(['exec','-i',container,'psql','-U','g1_tests','-d',database,'-v','ON_ERROR_STOP=1','-tA'],{input:sql,encoding:'utf8'}).trim();
const check=call(['exec',...environment,container,'psql','-X','-tAc',"select json_build_object('database',current_database(),'tables',(select count(*) from pg_tables where schemaname='movie_app'))"],{env:remote,encoding:'utf8'}).trim();
console.log('Remote read-only connection:',check);
if(process.argv.includes('--inspect'))process.exit(0);
const hash=data=>createHash('sha256').update(data).digest('hex');
const backupPath=join(output,'before-upgrade.dump.aesgcm');let keyPath,archive,packed;
if(process.argv.includes('--resume-restore')){
 const manifest=JSON.parse(readFileSync(join(output,'backup-manifest.json'),'utf8'));
 keyPath=manifest.keyPath;packed=readFileSync(backupPath);
 if(hash(packed)!==manifest.encryptedSha256)throw new Error('Stored backup checksum mismatch');
}else{
 if(existsSync(backupPath))throw new Error('An encrypted recovery archive already exists; preserve it before preparing another upgrade');
 archive=call(['exec',...environment,container,'pg_dump','--format=custom','--no-owner','--no-acl'],{env:remote});
 const key=randomBytes(32),iv=randomBytes(12),cipher=createCipheriv('aes-256-gcm',key,iv);
 const encrypted=Buffer.concat([cipher.update(archive),cipher.final()]);packed=Buffer.concat([iv,cipher.getAuthTag(),encrypted]);
 writeFileSync(backupPath,packed,{mode:0o600,flag:'wx'});
 const keyDir=mkdtempSync(join(tmpdir(),'movie-ticket-g6-recovery-'));keyPath=join(keyDir,'backup.key');writeFileSync(keyPath,key,{mode:0o600});
 writeFileSync(join(output,'backup-manifest.json'),JSON.stringify({project:PROJECT,backupPath,keyPath,archiveSha256:hash(archive),encryptedSha256:hash(packed),bytes:packed.length,createdAt:new Date().toISOString()},null,2),{flag:'wx'});
}
// Verify saved bytes before using the actual native archive to rehearse restoration.
const saved=readFileSync(backupPath),decipher=createDecipheriv('aes-256-gcm',readFileSync(keyPath),saved.subarray(0,12));
decipher.setAuthTag(saved.subarray(12,28));const restored=Buffer.concat([decipher.update(saved.subarray(28)),decipher.final()]);
const savedManifest=JSON.parse(readFileSync(join(output,'backup-manifest.json'),'utf8'));
if(hash(restored)!==savedManifest.archiveSha256)throw new Error('Backup authentication/readback failed');
archive=restored;
const toc=call(['exec','-i',container,'pg_restore','--list'],{input:restored,encoding:'utf8'});
const exists=call(['exec',container,'psql','-U','g1_tests','-d','g1_tests','-tAc',`select 1 from pg_database where datname='${database}'`],{encoding:'utf8'}).trim();
if(exists&&!process.argv.includes('--resume-restore'))throw new Error('Disposable rehearsal database already exists; preserve and inspect it before another rehearsal');
if(!exists)call(['exec',container,'createdb','-U','g1_tests',database]);
if(local("select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='movie_app'")!=='0')throw new Error('Resume only into an empty inspected application schema');
local('create schema if not exists extensions; create extension if not exists btree_gist with schema extensions;create schema if not exists movie_app;');
call(['exec','-i',container,'pg_restore','--no-owner','--no-acl','--exit-on-error','--single-transaction','--schema=movie_app','-U','g1_tests','-d',database],{input:restored});
const before=JSON.parse(local(`select json_object_agg(tablename,fingerprint) from (
 select t.tablename,(xpath('/row/fingerprint/text()',query_to_xml(format('select count(*)::text||'':''||md5(coalesce(string_agg(row_to_json(x)::text,'''' order by row_to_json(x)::text),'''')) as fingerprint from movie_app.%I x',t.tablename),false,true,'')))[1]::text fingerprint
 from pg_tables t where schemaname='movie_app') q;`));
if(Object.keys(before).length!==42)throw new Error('Expected inspected V3-V5 42-table baseline');
// Preserve every original column fingerprint despite additive V9/V12 columns.
local(`create schema rehearsal_evidence;create table rehearsal_evidence.original_columns as select table_name,string_agg(format('%I',column_name),',' order by ordinal_position) cols from information_schema.columns where table_schema='movie_app' group by table_name;`);
const paths=['V6__finite_settings_timestamps.sql','V7__email_change_operations.sql','V8__catalog_time_and_archived_screening_guards.sql','V9__showtime_versions_and_unused_inventory.sql','V10__showtime_purchase_serialization.sql','V11__screening_revision_references.sql','V12__payment_dispatch_evidence.sql','V13__original_vnd_system_reversal.sql'];
const hashes={};for(const file of paths){const sql=readFileSync('backend/src/main/resources/db/migration/'+file,'utf8').replaceAll('\r\n','\n');hashes[file]=hash(sql);local(sql);}
const after=JSON.parse(local(`select json_object_agg(table_name,fingerprint) from (
 select t.table_name,(xpath('/row/fingerprint/text()',query_to_xml(format('select count(*)::text||'':''||md5(coalesce(string_agg(row_to_json(x)::text,'''' order by row_to_json(x)::text),'''')) as fingerprint from (select %s from movie_app.%I) x',t.cols,t.table_name),false,true,'')))[1]::text fingerprint
 from rehearsal_evidence.original_columns t) q;`));
if(JSON.stringify(before)!==JSON.stringify(after)){
 for(const name of Object.keys(before))if(before[name]!==after[name])throw new Error('Original data changed in rehearsal: '+name);
}
const counts=JSON.parse(local("select json_build_object('tables',count(*),'rls',count(*) filter(where c.relrowsecurity)) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname='movie_app' and c.relkind='r'"));
if(counts.tables!==45||counts.rls!==45)throw new Error('Expected 45 RLS tables after upgrade');
const manifest={project:PROJECT,createdAt:new Date().toISOString(),backupPath,keyPath,archiveSha256:hash(archive),encryptedSha256:hash(packed),bytes:packed.length,tocEntries:toc.split('\n').length,
 recoveryScope:'Full native database archive; authenticated readback and application-schema restore rehearsed. Managed Supabase schemas not restored into vanilla PostgreSQL.',
 database,migrations:hashes,originalTables:42,originalFingerprintsPreserved:true,before,after,...counts,status:'PASS'};
writeFileSync(join(output,'rehearsal.json'),JSON.stringify(manifest,null,2));
console.log(JSON.stringify({status:'PASS',encryptedBackup:backupPath,keyOutsideRepository:true,originalTables:42,fingerprintsPreserved:true,...counts}));
