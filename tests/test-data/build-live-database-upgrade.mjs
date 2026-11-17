import {readFile,writeFile,mkdir} from 'node:fs/promises';
import {createHash} from 'node:crypto';

const stamp=new Date().toISOString().replaceAll(/[-:TZ.]/g,'').slice(0,14);
const backup=process.argv[2]??`movie_app_pre_srs_${stamp.slice(0,8)}_${stamp.slice(8)}`;
if(!/^movie_app_pre_srs_\d{8}_\d{6}$/.test(backup)) throw new Error('Invalid private recovery schema name');
const files=['V3__versioned_settings_and_counter_sales.sql','V4__refunds_and_admission_rights.sql','V5__reporting_and_retention_evidence.sql'];
const sources=[];const hashes={};
for(const name of files){
  const sql=(await readFile('backend/src/main/resources/db/migration/'+name,'utf8')).replaceAll('\r\n','\n');
  hashes[name]=createHash('sha256').update(sql).digest('hex');
  if(!/^BEGIN;$/m.test(sql)||!/^COMMIT;\s*$/m.test(sql))throw new Error('Expected transactional source: '+name);
  sources.push(`-- Source: ${name}; sha256 ${hashes[name]}\n`+sql.replace(/^BEGIN;\r?\n/m,'').replace(/^COMMIT;\s*$/m,''));
}
const before=`-- Generated atomic deployment of reviewed V3..V5, not a new-schema creation script.
-- Recovery point is private and on the SAME database, not an off-site disaster-recovery backup.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='120s';
SET LOCAL search_path=movie_app,extensions,public;
DO $$ DECLARE tables text;
BEGIN
  IF (SELECT count(*) FROM pg_tables WHERE schemaname='movie_app')<>22 OR
    to_regclass('movie_app.system_setting_versions') IS NOT NULL OR
    to_regprocedure('movie_app.guard_booking_changes()') IS NULL THEN
    RAISE EXCEPTION 'Expected unupgraded V1+V2; inspect installed schema/history before deployment';
  END IF;
  SELECT string_agg(format('movie_app.%I',tablename),',' ORDER BY tablename) INTO tables
  FROM pg_tables WHERE schemaname='movie_app';
  EXECUTE 'LOCK TABLE '||tables||' IN ACCESS EXCLUSIVE MODE';
END $$;
CREATE SCHEMA ${backup};
REVOKE ALL ON SCHEMA ${backup} FROM PUBLIC;
CREATE TABLE ${backup}.schema_objects(kind text NOT NULL,name text NOT NULL,definition text NOT NULL);
CREATE TABLE ${backup}.table_manifest(table_name text PRIMARY KEY,columns_sql text NOT NULL,
  row_count bigint NOT NULL,data_fingerprint text NOT NULL);
CREATE TABLE ${backup}.deployment_metadata(created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
  database_version text NOT NULL,migration_hashes jsonb NOT NULL);
INSERT INTO ${backup}.deployment_metadata(database_version,migration_hashes)
VALUES(version(),'${JSON.stringify(hashes)}'::jsonb);
INSERT INTO ${backup}.schema_objects SELECT 'FUNCTION',p.oid::regprocedure::text,pg_get_functiondef(p.oid)
FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='movie_app';
INSERT INTO ${backup}.schema_objects SELECT 'CONSTRAINT',conrelid::regclass::text||'.'||conname,pg_get_constraintdef(oid)
FROM pg_constraint WHERE connamespace='movie_app'::regnamespace;
INSERT INTO ${backup}.schema_objects SELECT 'INDEX',indexname,indexdef FROM pg_indexes WHERE schemaname='movie_app';
INSERT INTO ${backup}.schema_objects SELECT 'TRIGGER',t.tgrelid::regclass::text||'.'||t.tgname,pg_get_triggerdef(t.oid)
FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname='movie_app' AND NOT t.tgisinternal;
INSERT INTO ${backup}.schema_objects SELECT 'TABLE_COLUMNS',c.relname,
  jsonb_agg(jsonb_build_object('name',a.attname,'type',format_type(a.atttypid,a.atttypmod),
    'not_null',a.attnotnull,'default',pg_get_expr(d.adbin,d.adrelid)) ORDER BY a.attnum)::text
FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_attribute a ON a.attrelid=c.oid
LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum
WHERE n.nspname='movie_app' AND c.relkind='r' AND a.attnum>0 AND NOT a.attisdropped GROUP BY c.relname;
INSERT INTO ${backup}.schema_objects SELECT 'TABLE_ACCESS',c.relname,
  jsonb_build_object('rls',c.relrowsecurity,'force_rls',c.relforcerowsecurity,'acl',c.relacl)::text
FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='movie_app' AND c.relkind='r';
DO $$ DECLARE tab record; cols text; n bigint; fingerprint text; role_name text;
BEGIN
  FOR tab IN SELECT tablename FROM pg_tables WHERE schemaname='movie_app' ORDER BY tablename LOOP
    EXECUTE format('CREATE TABLE ${backup}.%I AS TABLE movie_app.%I',tab.tablename,tab.tablename);
    SELECT string_agg(format('%I',attname),',' ORDER BY attnum) INTO cols FROM pg_attribute
    WHERE attrelid=format('movie_app.%I',tab.tablename)::regclass AND attnum>0 AND NOT attisdropped;
    EXECUTE format('SELECT count(*),md5(coalesce(string_agg(row_to_json(x)::text,E''\\n'' ORDER BY row_to_json(x)::text),'''')) FROM (SELECT %s FROM ${backup}.%I) x',cols,tab.tablename)
      INTO n,fingerprint;
    INSERT INTO ${backup}.table_manifest VALUES(tab.tablename,cols,n,fingerprint);
  END LOOP;
  FOR tab IN SELECT tablename FROM pg_tables WHERE schemaname='${backup}' LOOP
    EXECUTE format('ALTER TABLE ${backup}.%I ENABLE ROW LEVEL SECURITY',tab.tablename);
  END LOOP;
  REVOKE ALL ON ALL TABLES IN SCHEMA ${backup} FROM PUBLIC;
  FOREACH role_name IN ARRAY ARRAY['anon','authenticated','service_role','authenticator'] LOOP
    IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname=role_name) THEN
      EXECUTE format('REVOKE ALL ON SCHEMA ${backup} FROM %I',role_name);
      EXECUTE format('REVOKE ALL ON ALL TABLES IN SCHEMA ${backup} FROM %I',role_name);
    END IF;
  END LOOP;
END $$;
`;
const after=`
-- Validate all original column values while the same source-table locks remain held.
SET CONSTRAINTS ALL IMMEDIATE;
DO $$ DECLARE tab record; n bigint; fingerprint text;
BEGIN
  FOR tab IN SELECT * FROM ${backup}.table_manifest LOOP
    EXECUTE format('SELECT count(*),md5(coalesce(string_agg(row_to_json(x)::text,E''\\n'' ORDER BY row_to_json(x)::text),'''')) FROM (SELECT %s FROM movie_app.%I) x',tab.columns_sql,tab.table_name)
      INTO n,fingerprint;
    IF n<>tab.row_count OR fingerprint<>tab.data_fingerprint THEN
      RAISE EXCEPTION 'Original data changed unexpectedly in %; rolling back whole upgrade',tab.table_name;
    END IF;
  END LOOP;
  IF (SELECT count(*) FROM pg_tables WHERE schemaname='movie_app')<>42 THEN RAISE EXCEPTION 'Expected 42 application tables'; END IF;
  IF EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
    WHERE n.nspname='movie_app' AND c.relkind='r' AND NOT c.relrowsecurity) THEN RAISE EXCEPTION 'RLS missing'; END IF;
END $$;
COMMIT;
`;
await mkdir('artifacts/schema-validation',{recursive:true});
await writeFile('artifacts/schema-validation/live-upgrade.sql',before+sources.join('\n')+after);
await writeFile('artifacts/schema-validation/live-upgrade-manifest.json',JSON.stringify({backupSchema:backup,hashes},null,2));
console.log('Built atomic upgrade with private recovery point:',backup);
