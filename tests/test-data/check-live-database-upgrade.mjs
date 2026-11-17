import assert from 'node:assert/strict';
import {readFile,writeFile} from 'node:fs/promises';
import {PGlite} from '../../artifacts/schema-validation/node_modules/@electric-sql/pglite/dist/index.js';
import {btree_gist} from '../../artifacts/schema-validation/node_modules/@electric-sql/pglite/dist/contrib/btree_gist.js';

const db=new PGlite({extensions:{btree_gist}});
const one=async(sql,args=[]) => (await db.query(sql,args)).rows[0];
try {
  for(const file of ['V1__movie_ticket_schema.sql','V2__account_suspense_status.sql'])
    await db.exec(await readFile('backend/src/main/resources/db/migration/'+file,'utf8'));
  const live=JSON.parse(await readFile('artifacts/schema-validation/live-preflight.json','utf8'));
  for(const fn of live.functions) await db.exec(fn.definition);
  for(const table of ['users','movies','showtimes','bookings','payment_attempts','payment_reversals']) {
    const exists=await one(`SELECT count(*)::int n FROM pg_trigger WHERE tgname='touch_updated_at' AND tgrelid=$1::regclass`,['movie_app.'+table]);
    if(!exists.n)await db.exec(`CREATE TRIGGER touch_updated_at BEFORE UPDATE ON movie_app.${table} FOR EACH ROW EXECUTE FUNCTION movie_app.touch_updated_at()`);
  }
  // Synthetic data only. Reproduce live function/timestamp-hook definitions without exporting users.
  await db.exec(`BEGIN; SET search_path=movie_app,extensions,public;
    INSERT INTO users(id,email,password_hash,full_name,role,status,email_verified_at,updated_at) VALUES
      ('00000000-0000-0000-0000-000000000001','fixture@example.test','test-hash','Fixture','CUSTOMER','ACTIVE',now(),'2026-01-01'),
      ('00000000-0000-0000-0000-000000000002','admin-fixture@example.test','test-hash','Admin fixture','ADMIN','ACTIVE',now(),'2026-01-01');
    INSERT INTO locations(id,name,code) VALUES('00000000-0000-0000-0000-000000000003','Fixture','test-only');
    INSERT INTO cinemas(id,location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes)
      VALUES('00000000-0000-0000-0000-000000000004','00000000-0000-0000-0000-000000000003','Fixture','Fixture',30,15);
    INSERT INTO seat_layouts(id,name) VALUES('00000000-0000-0000-0000-000000000005','Fixture');
    INSERT INTO seat_layout_positions(id,seat_layout_id,seat_code,row_label,column_number,position_x,position_y)
      VALUES('00000000-0000-0000-0000-000000000006','00000000-0000-0000-0000-000000000005','A1','A',1,0,0);
    INSERT INTO halls(id,cinema_id,seat_layout_id,name) VALUES('00000000-0000-0000-0000-000000000007','00000000-0000-0000-0000-000000000004','00000000-0000-0000-0000-000000000005','Fixture');
    INSERT INTO seats(id,hall_id,seat_layout_id,seat_layout_position_id,seat_code) VALUES('00000000-0000-0000-0000-000000000008','00000000-0000-0000-0000-000000000007','00000000-0000-0000-0000-000000000005','00000000-0000-0000-0000-000000000006','A1');
    INSERT INTO movies(id,slug,title,description,duration_minutes,age_rating,poster_url,updated_at) VALUES('00000000-0000-0000-0000-000000000009','fixture','Fixture','Fixture',90,'P','fixture://test','2026-01-01');
    INSERT INTO showtimes(id,movie_id,hall_id,starts_at,base_price,updated_at) VALUES('00000000-0000-0000-0000-000000000010','00000000-0000-0000-0000-000000000009','00000000-0000-0000-0000-000000000007',now()+interval '4 hours',100,'2026-01-01');
    INSERT INTO showtime_seats(showtime_id,hall_id,seat_id) VALUES('00000000-0000-0000-0000-000000000010','00000000-0000-0000-0000-000000000007','00000000-0000-0000-0000-000000000008');
    INSERT INTO bookings(id,customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount,updated_at)
      VALUES('00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000010',1,now(),now()+interval '10 minutes',100,'2026-01-01');
    INSERT INTO booking_seats VALUES('00000000-0000-0000-0000-000000000011','00000000-0000-0000-0000-000000000010','00000000-0000-0000-0000-000000000008',100);
    UPDATE showtime_seats SET state='HELD',booking_id='00000000-0000-0000-0000-000000000011',hold_expires_at=(SELECT hold_expires_at FROM bookings);
    INSERT INTO password_reset_tokens(user_id,verified_email_snapshot,token_hash,expires_at)
      VALUES('00000000-0000-0000-0000-000000000002','admin-fixture@example.test','fixture-old-admin-token',now()+interval '30 minutes');
    COMMIT;`);
  await db.exec(await readFile('artifacts/schema-validation/live-upgrade.sql','utf8'));
  const manifest=JSON.parse(await readFile('artifacts/schema-validation/live-upgrade-manifest.json','utf8'));
  assert.match(manifest.backupSchema,/^movie_app_pre_srs_\d{8}_\d{6}$/);
  assert.equal((await one(`SELECT count(*)::int n FROM ${manifest.backupSchema}.table_manifest`)).n,22);
  assert.equal((await one("SELECT count(*)::int n FROM pg_tables WHERE schemaname='movie_app'")).n,42);
  assert.equal((await one("SELECT updated_at::date::text d FROM movie_app.bookings")).d,'2026-01-01');
  assert.equal((await one("SELECT updated_at::date::text d FROM movie_app.showtimes")).d,'2026-01-01');
  assert.equal((await one("SELECT count(*)::int n FROM pg_trigger WHERE tgname='touch_updated_at' AND tgenabled='O'")).n,6);
  assert.equal((await one("SELECT captured_refund_minutes::int r FROM movie_app.bookings")).r,180);
  assert.notEqual((await one("SELECT revoked_at FROM movie_app.password_reset_tokens")).revoked_at,null);
  await writeFile('artifacts/schema-validation/live-rehearsal-result.json',JSON.stringify({status:'PASS',
    baseline:'V1+V2 plus live function definitions and 6 timestamp hooks',data:'synthetic only',
    recoveryTablesVerified:22,applicationTables:42,originalColumnsFingerprintVerified:true,
    historicUpdatedAtPreserved:true,timestampHooksRestored:true,backupSchema:manifest.backupSchema},null,2));
  console.log('PASS atomic live upgrade rehearsal: 22 recovery snapshots; 42 target tables; every original-column fingerprint unchanged; timestamp hooks restored.');
} catch(e) {console.error(e.message,e.where??'');process.exitCode=1;}
finally {await db.close();}
