import {readFileSync,mkdirSync,writeFileSync} from 'node:fs';
import {createHash} from 'node:crypto';

// Local test delivery only. Never accept an environment-selected database name.
export function upgradeG3Database(database,execute) {
 if(!['g3_tests','g3_browser_tests'].includes(database))throw new Error('Only named disposable G3 databases are allowed');
 if(!execute("select 1 from pg_namespace where nspname='movie_app'"))return; // Empty target is installed by its test harness.
 if(!execute("select to_regclass('movie_app.email_change_operations')"))throw new Error('Existing G3 DB requires V7; do not replay installed migrations');
 if(execute("select 1 from pg_trigger where tgname='validate_new_showtime_movie' and tgrelid='movie_app.showtimes'::regclass"))return;
 const names=execute("select table_name from information_schema.tables where table_schema='movie_app' and table_type='BASE TABLE' order by table_name").split(/\r?\n/);
 const fingerprint=()=>Object.fromEntries(names.map(name=>{
  if(!/^[a-z_]+$/.test(name))throw new Error('Unexpected application table name');
  return [name,execute(`select count(*)::text||':'||md5(coalesce(string_agg(row_to_json(t)::text,'' order by row_to_json(t)::text),'')) from movie_app.${name} t`)];
 }));
 const before=fingerprint();
 const source=readFileSync('backend/src/main/resources/db/migration/V8__catalog_time_and_archived_screening_guards.sql','utf8');
 execute(source);
 const after=fingerprint();
 if(JSON.stringify(before)!==JSON.stringify(after))throw new Error('V8 must preserve every application row');
 mkdirSync('artifacts/g3-e2e',{recursive:true});
 writeFileSync(`artifacts/g3-e2e/v8-upgrade-${database}.json`,JSON.stringify({database,sha256:createHash('sha256').update(source.replaceAll('\r\n','\n')).digest('hex'),tables:names.length,before,after,status:'PASS'},null,2));
 console.log(`PASS V8 populated local upgrade: ${database}, ${names.length} unchanged table fingerprints`);
}
