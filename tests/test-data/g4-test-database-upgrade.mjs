import {readFileSync} from 'node:fs';

export function upgradeG4Database(database,execute){
 if(!['g4_tests','g4_browser_tests'].includes(database))throw new Error('Only disposable G4 databases are allowed');
 if(!execute("select 1 from pg_namespace where nspname='movie_app'"))return;
 if(!execute("select 1 from pg_trigger where tgname='validate_new_showtime_movie' and tgrelid='movie_app.showtimes'::regclass"))throw new Error('G4 DB requires V8; never replay installed migrations');
 if(!execute("select 1 from information_schema.columns where table_schema='movie_app' and table_name='showtimes' and column_name='version'")){
  execute(readFileSync('backend/src/main/resources/db/migration/V9__showtime_versions_and_unused_inventory.sql','utf8'));
  console.log(`Applied V9 to disposable ${database}`);
 }
}
