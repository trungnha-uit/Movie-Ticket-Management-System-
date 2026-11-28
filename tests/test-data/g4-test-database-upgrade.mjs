import {readFileSync,mkdirSync,writeFileSync} from 'node:fs';
import {randomUUID,createHash} from 'node:crypto';

export function upgradeG4Database(database,execute){
 if(!['g4_tests','g4_browser_tests'].includes(database))throw new Error('Only disposable G4 databases are allowed');
 if(!execute("select 1 from pg_namespace where nspname='movie_app'"))return;
 if(!execute("select 1 from pg_trigger where tgname='validate_new_showtime_movie' and tgrelid='movie_app.showtimes'::regclass"))throw new Error('G4 DB requires V8; never replay installed migrations');
 if(!execute("select 1 from information_schema.columns where table_schema='movie_app' and table_name='showtimes' and column_name='version'")){
  execute(readFileSync('backend/src/main/resources/db/migration/V9__showtime_versions_and_unused_inventory.sql','utf8'));
  console.log(`Applied V9 to disposable ${database}`);
 }
 if(!execute("select to_regclass('movie_app.booking_screening_revisions')")){
  // Populate a legal synthetic purchase before rehearsing the additive upgrade.
  const actor=randomUUID();
  execute(`insert into movie_app.users(id,email,password_hash,full_name,role,status,email_verified_at) values('${actor}','g4-upgrade-${actor}@example.test','synthetic-unusable-hash','G4 upgrade Customer','CUSTOMER','ACTIVE',now())`);
  execute(readFileSync('backend/src/test/resources/g2-purchase.sql','utf8').replace('%s',actor).replace('fixture://poster','http://127.0.0.1:15180/images/chronicles-of-dust.png'));
  const tables=execute("select table_name from information_schema.tables where table_schema='movie_app' and table_type='BASE TABLE' order by table_name").split(/\r?\n/);
  const fingerprint=()=>Object.fromEntries(tables.map(table=>{
   if(!/^[a-z_]+$/.test(table))throw new Error('Unexpected table name');
   return [table,execute(`select count(*)::text||':'||md5(coalesce(string_agg(row_to_json(t)::text,'' order by row_to_json(t)::text),'')) from movie_app.${table} t`)];
  }));
  const before=fingerprint();const bookings=Number(execute('select count(*) from movie_app.bookings'));
  const source=readFileSync('backend/src/main/resources/db/migration/V10__showtime_purchase_serialization.sql','utf8');execute(source);
  const after=fingerprint();if(JSON.stringify(before)!==JSON.stringify(after))throw new Error('V10 changed original application rows');
  if(Number(execute("select count(*) from movie_app.booking_screening_revisions where provenance='G4_BASELINE'"))!==bookings)throw new Error('Missing baseline Booking references');
  mkdirSync('artifacts/g4-e2e',{recursive:true});
  writeFileSync(`artifacts/g4-e2e/v10-upgrade-${database}.json`,JSON.stringify({database,sha256:createHash('sha256').update(source.replaceAll('\r\n','\n')).digest('hex'),originalTables:tables.length,bookings,before,after,status:'PASS'},null,2));
  console.log(`PASS V10 populated upgrade ${database}: ${tables.length} unchanged original tables and ${bookings} explicit baseline Booking references`);
 }
 if(!execute("select 1 from information_schema.columns where table_schema='movie_app' and table_name='showtime_revisions' and column_name='movie_id'")){
  execute(readFileSync('backend/src/main/resources/db/migration/V11__screening_revision_references.sql','utf8'));
  console.log(`Applied V11 historical Movie/Hall references to disposable ${database}`);
 }
}
