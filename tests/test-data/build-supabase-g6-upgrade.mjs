import {readFile,writeFile,mkdir} from 'node:fs/promises';
import {createHash} from 'node:crypto';

// Build only. Execution is a separate Supabase apply_migration call after inspection/native rehearsal.
const output='artifacts/supabase-g6-upgrade';
const stamp=new Date().toISOString().replaceAll(/[-:TZ.]/g,'').slice(0,14);
const recovery=`movie_app_pre_g6_${stamp.slice(0,8)}_${stamp.slice(8)}`;
const files=['V6__finite_settings_timestamps.sql','V7__email_change_operations.sql','V8__catalog_time_and_archived_screening_guards.sql',
 'V9__showtime_versions_and_unused_inventory.sql','V10__showtime_purchase_serialization.sql','V11__screening_revision_references.sql',
 'V12__payment_dispatch_evidence.sql','V13__original_vnd_system_reversal.sql'];
const sources=[],hashes={};
for(const file of files){
 const source=(await readFile('backend/src/main/resources/db/migration/'+file,'utf8')).replaceAll('\r\n','\n');
 if(!/^BEGIN;$/m.test(source)||!/^COMMIT;\s*$/m.test(source))throw new Error('Expected transactional source '+file);
 hashes[file]=createHash('sha256').update(source).digest('hex');
 sources.push(`-- ${file}: ${hashes[file]}\n`+source.replace(/^BEGIN;\n/m,'').replace(/^COMMIT;\s*$/m,''));
}
const rehearsal=JSON.parse(await readFile(output+'/rehearsal.json','utf8'));
if(rehearsal.status!=='PASS'||!rehearsal.originalFingerprintsPreserved||JSON.stringify(hashes)!==JSON.stringify(rehearsal.migrations))
 throw new Error('A successful native backup/restore rehearsal of these exact sources is required');
const before=`-- Additive V6-V13 upgrade from inspected installed V3-V5 bundle.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='120s';
SET LOCAL search_path=movie_app,extensions,public;
DO $$ DECLARE names text;
BEGIN
 IF (select count(*) from pg_tables where schemaname='movie_app')<>42 OR
    to_regclass('movie_app.email_change_operations') IS NOT NULL OR
    to_regclass('movie_app.showtime_revisions') IS NOT NULL OR
    to_regprocedure('movie_app.guard_attempt_dispatch()') IS NOT NULL OR
    EXISTS(select 1 from pg_constraint where connamespace='movie_app'::regnamespace and conname='settings_finite_effective_at') THEN
  RAISE EXCEPTION 'Expected inspected V3-V5 baseline; never replay installed migrations';
 END IF;
 SELECT string_agg(format('movie_app.%I',tablename),',' ORDER BY tablename) INTO names FROM pg_tables WHERE schemaname='movie_app';
 EXECUTE 'LOCK TABLE '||names||' IN ACCESS EXCLUSIVE MODE';
 IF EXISTS(select 1 from payment_attempts where status in ('CREATED','PENDING','UNKNOWN')) OR
    EXISTS(select 1 from payment_reversals where status in ('REQUESTED','PENDING','UNKNOWN')) OR
    EXISTS(select 1 from bookings where status='HELD') THEN
  RAISE EXCEPTION 'Coordinate active purchases before this deployment';
 END IF;
END $$;
CREATE SCHEMA ${recovery};
REVOKE ALL ON SCHEMA ${recovery} FROM PUBLIC;
CREATE TABLE ${recovery}.table_manifest(table_name text PRIMARY KEY,columns_sql text NOT NULL,row_count bigint NOT NULL,fingerprint text NOT NULL);
CREATE TABLE ${recovery}.schema_objects(kind text NOT NULL,name text NOT NULL,definition text NOT NULL);
CREATE TABLE ${recovery}.deployment_metadata(created_at timestamptz NOT NULL DEFAULT clock_timestamp(),sources jsonb NOT NULL,encrypted_backup_sha256 text NOT NULL);
INSERT INTO ${recovery}.deployment_metadata(sources,encrypted_backup_sha256) VALUES('${JSON.stringify(hashes)}'::jsonb,'${rehearsal.encryptedSha256}');
INSERT INTO ${recovery}.schema_objects SELECT 'FUNCTION',p.oid::regprocedure::text,pg_get_functiondef(p.oid) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='movie_app';
INSERT INTO ${recovery}.schema_objects SELECT 'CONSTRAINT',conrelid::regclass::text||'.'||conname,pg_get_constraintdef(oid) FROM pg_constraint WHERE connamespace='movie_app'::regnamespace;
INSERT INTO ${recovery}.schema_objects SELECT 'INDEX',indexname,indexdef FROM pg_indexes WHERE schemaname='movie_app';
INSERT INTO ${recovery}.schema_objects SELECT 'TRIGGER',t.tgrelid::regclass::text||'.'||t.tgname,pg_get_triggerdef(t.oid) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='movie_app' AND NOT t.tgisinternal;
INSERT INTO ${recovery}.schema_objects SELECT 'VIEW',c.relname,pg_get_viewdef(c.oid,true) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='movie_app' AND c.relkind='v';
INSERT INTO ${recovery}.schema_objects SELECT 'TABLE_ACCESS',c.relname,jsonb_build_object('rls',c.relrowsecurity,'acl',c.relacl)::text FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='movie_app' AND c.relkind='r';
DO $$ DECLARE t record; cols text; n bigint; fingerprint text; role_name text;
BEGIN
 FOR t IN SELECT tablename FROM pg_tables WHERE schemaname='movie_app' ORDER BY tablename LOOP
  EXECUTE format('CREATE TABLE ${recovery}.%I AS TABLE movie_app.%I',t.tablename,t.tablename);
  SELECT string_agg(format('%I',attname),',' ORDER BY attnum) INTO cols FROM pg_attribute
   WHERE attrelid=format('movie_app.%I',t.tablename)::regclass AND attnum>0 AND NOT attisdropped;
  EXECUTE format('SELECT count(*),md5(coalesce(string_agg(row_to_json(x)::text,'''' ORDER BY row_to_json(x)::text),'''')) FROM (SELECT %s FROM ${recovery}.%I) x',cols,t.tablename) INTO n,fingerprint;
  INSERT INTO ${recovery}.table_manifest VALUES(t.tablename,cols,n,fingerprint);
 END LOOP;
 FOR t IN SELECT tablename FROM pg_tables WHERE schemaname='${recovery}' LOOP
  EXECUTE format('ALTER TABLE ${recovery}.%I ENABLE ROW LEVEL SECURITY',t.tablename);
 END LOOP;
 REVOKE ALL ON ALL TABLES IN SCHEMA ${recovery} FROM PUBLIC;
 FOREACH role_name IN ARRAY ARRAY['anon','authenticated','service_role','authenticator'] LOOP
  IF EXISTS(select 1 from pg_roles where rolname=role_name) THEN
   EXECUTE format('REVOKE ALL ON SCHEMA ${recovery} FROM %I',role_name);
   EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA ${recovery} FROM %I',role_name);
  END IF;
 END LOOP;
END $$;
`;
const after=`
SET CONSTRAINTS ALL IMMEDIATE;
DO $$ DECLARE t record; n bigint; fingerprint text;
BEGIN
 FOR t IN SELECT * FROM ${recovery}.table_manifest LOOP
  EXECUTE format('SELECT count(*),md5(coalesce(string_agg(row_to_json(x)::text,'''' ORDER BY row_to_json(x)::text),'''')) FROM (SELECT %s FROM movie_app.%I) x',t.columns_sql,t.table_name) INTO n,fingerprint;
  IF n<>t.row_count OR fingerprint<>t.fingerprint THEN RAISE EXCEPTION 'Original-column data changed in %, rolling back',t.table_name; END IF;
 END LOOP;
 IF (select count(*) from pg_tables where schemaname='movie_app')<>45 THEN RAISE EXCEPTION 'Expected 45 application tables'; END IF;
 IF EXISTS(select 1 from pg_class c join pg_namespace ns on ns.oid=c.relnamespace where ns.nspname='movie_app' and c.relkind='r' and not c.relrowsecurity) THEN RAISE EXCEPTION 'Application RLS must remain enabled'; END IF;
END $$;
COMMIT;
`;
await mkdir(output,{recursive:true});const sql=before+sources.join('\n')+after;
await writeFile(output+'/upgrade.sql',sql);
await writeFile(output+'/deployment-manifest.json',JSON.stringify({project:'leucrucxpewlycahddvt',recoverySchema:recovery,sources:hashes,querySha256:createHash('sha256').update(sql).digest('hex'),bytes:Buffer.byteLength(sql)},null,2));
console.log('Built reviewed V6-V13 atomic upgrade with private recovery schema:',recovery);
