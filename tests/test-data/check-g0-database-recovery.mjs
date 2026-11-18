import assert from 'node:assert/strict';
import {createHash, randomUUID} from 'node:crypto';
import {mkdir, readFile, writeFile} from 'node:fs/promises';
import {resolve} from 'node:path';
import {pathToFileURL} from 'node:url';

// Entirely isolated. No connection URL, .env, live database or provider access.
const engineRoot=resolve(process.env.SCHEMA_TEST_ENGINE_ROOT ?? 'artifacts/schema-validation/node_modules/@electric-sql/pglite');
const {PGlite}=await import(pathToFileURL(resolve(engineRoot,'dist/index.js')));
const {btree_gist}=await import(pathToFileURL(resolve(engineRoot,'dist/contrib/btree_gist.js')));
const names=['V1__movie_ticket_schema.sql','V2__account_suspense_status.sql','V3__versioned_settings_and_counter_sales.sql','V4__refunds_and_admission_rights.sql','V5__reporting_and_retention_evidence.sql'];
const sql=await Promise.all(names.map(n=>readFile(`backend/src/main/resources/db/migration/${n}`,'utf8')));
const output='artifacts/g0-database-recovery';
await mkdir(output,{recursive:true});
const results=[];
const databases=[];
const open=async options=>{const db=new PGlite({extensions:{btree_gist},...options});databases.push(db);await db.waitReady;return db;};
const row=async(db,q,args=[]) => (await db.query(q,args)).rows[0];
const check=async(name,action)=>{await action();results.push({name,status:'PASS'});console.log('PASS',name);};
const quote=name=>'"'+name.replaceAll('"','""')+'"';
async function inventory(db){return (await db.query(`SELECT table_name,column_name FROM information_schema.columns
  WHERE table_schema='movie_app' ORDER BY table_name,ordinal_position`)).rows.reduce((acc,r)=>{(acc[r.table_name]??=[]).push(r.column_name);return acc;},{});}
async function fingerprint(db,columns){
  const result={};
  for(const [table,cols] of Object.entries(columns)) result[table]=await row(db,`SELECT count(*)::int AS count,
    md5(coalesce(string_agg(j::text, E'\\n' ORDER BY j::text),'')) AS fingerprint
    FROM (SELECT to_jsonb(t) AS j FROM (SELECT ${cols.map(quote).join(',')} FROM movie_app.${quote(table)}) t) s`);
  return result;
}
async function definitions(db){return (await db.query(`SELECT 'constraint' kind,c.conname name,pg_get_constraintdef(c.oid) def
 FROM pg_constraint c JOIN pg_namespace n ON n.oid=c.connamespace WHERE n.nspname='movie_app'
 UNION ALL SELECT 'function',p.oid::regprocedure::text,pg_get_functiondef(p.oid)
 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='movie_app'
 UNION ALL SELECT 'trigger',c.relname||'.'||t.tgname,pg_get_triggerdef(t.oid)||':'||t.tgenabled::text
 FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
 WHERE n.nspname='movie_app' AND NOT t.tgisinternal
 ORDER BY 1,2,3`)).rows;}
async function backup(db,name){
 const dump=await db.dumpDataDir();const bytes=Buffer.from(await dump.arrayBuffer());
 const file=`${output}/${name}.tar.gz`;await writeFile(file,bytes);
 const persisted=await readFile(file);assert.deepEqual(persisted,bytes,'Backup bytes changed on disk');
 return {blob:new Blob([persisted]),bytes:persisted.length,sha256:createHash('sha256').update(persisted).digest('hex')};
}
const evidence={engine:'PGlite isolated PostgreSQL',liveDatabaseModified:false,nativeConcurrencyTested:false,
  productionRecoveryClaim:false,sources:names.map((name,i)=>({name,sha256:createHash('sha256').update(sql[i].replaceAll('\r\n','\n')).digest('hex')})),results};
try {
 const db=await open();
 for(const source of sql.slice(0,2))await db.exec(source);
 const admin=(await row(db,`INSERT INTO movie_app.users(email,full_name,role,status,email_verified_at,password_hash)
 VALUES('g0-admin@example.test','G0 synthetic Admin','ADMIN','ACTIVE',now(),'synthetic-unusable-login-hash') RETURNING id`)).id;
 const customer=(await row(db,`INSERT INTO movie_app.users(email,full_name,role,status,email_verified_at,password_hash)
 VALUES('g0-customer@example.test','G0 synthetic Customer','CUSTOMER','ACTIVE',now(),'synthetic-unusable-login-hash') RETURNING id`)).id;
 const location=(await row(db,"INSERT INTO movie_app.locations(name,code) VALUES('G0 fixture','G0') RETURNING id")).id;
 const cinema=(await row(db,`INSERT INTO movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes)
 VALUES($1,'G0 Cinema','Synthetic',30,15) RETURNING id`,[location])).id;
 const layout=(await row(db,"INSERT INTO movie_app.seat_layouts(name) VALUES('G0 layout') RETURNING id")).id;
 const hall=(await row(db,"INSERT INTO movie_app.halls(cinema_id,seat_layout_id,name) VALUES($1,$2,'G0 hall') RETURNING id",[cinema,layout])).id;
 const seats=[];
 for(let n=1;n<=2;n++)seats.push((await row(db,`WITH p AS (INSERT INTO movie_app.seat_layout_positions
 (seat_layout_id,seat_code,row_label,column_number,position_x,position_y) VALUES($1,$2,'A',$3::int,$3::int,0) RETURNING id)
 INSERT INTO movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code) SELECT $4,$1,id,$2 FROM p RETURNING id`,[layout,'A'+n,n,hall])).id);
 const movie=(await row(db,`INSERT INTO movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url)
 VALUES('g0-recovery','G0 recovery','Synthetic',120,'P','fixture://poster') RETURNING id`)).id;
 const showtime=(await row(db,`INSERT INTO movie_app.showtimes(movie_id,hall_id,starts_at,base_price)
 VALUES($1,$2,now()+interval '4 hours',100000) RETURNING id`,[movie,hall])).id;
 await db.query(`INSERT INTO movie_app.showtime_seats(showtime_id,hall_id,seat_id) SELECT $1,$2,id FROM movie_app.seats WHERE hall_id=$2`,[showtime,hall]);
 const bookings=[];
 for(const seat of seats){
  await db.exec('BEGIN');
  const b=await row(db,`INSERT INTO movie_app.bookings(customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount)
   VALUES($1,$2,1,now(),now()+interval '10 minutes',100000) RETURNING *`,[customer,showtime]);
  await db.query('INSERT INTO movie_app.booking_seats VALUES($1,$2,$3,100000)',[b.id,showtime,seat]);
  await db.query("UPDATE movie_app.showtime_seats SET state='HELD',booking_id=$1,hold_expires_at=$2 WHERE showtime_id=$3 AND seat_id=$4",[b.id,b.hold_expires_at,showtime,seat]);
  await db.exec('COMMIT');bookings.push(b);
 }
 // Synthetic provider proof only: this does not authenticate a real payment.
 await db.exec('BEGIN');
 const paid=bookings[1];
 const attempt=await row(db,`INSERT INTO movie_app.payment_attempts(booking_id,provider,provider_environment,payment_method,
 provider_reference,amount,currency,provider_amount,provider_currency,exchange_rate,status,is_active)
 VALUES($1,'FAKE','TEST','FAKE',$2,100000,'VND',100000,'VND',1,'SUCCESS',false) RETURNING id,provider_reference`,[paid.id,randomUUID()]);
 await db.query(`INSERT INTO movie_app.payment_events(payment_attempt_id,event_type,reported_status,verification_status,reported_amount,reported_currency,reported_reference)
 VALUES($1,'CALLBACK','SUCCESS','VERIFIED',100000,'VND',$2)`,[attempt.id,attempt.provider_reference]);
 await db.query("UPDATE movie_app.bookings SET status='CONFIRMED',confirmed_at=now() WHERE id=$1",[paid.id]);
 await db.query("UPDATE movie_app.showtime_seats SET state='BOOKED',hold_expires_at=NULL WHERE booking_id=$1",[paid.id]);
 await db.query(`INSERT INTO movie_app.tickets(booking_id,qr_token_hash,qr_token_ciphertext,qr_key_version,customer_name_snapshot,ticket_details_snapshot)
 VALUES($1::uuid,'g0-synthetic-token-hash',decode('01','hex'),'fixture','G0 Customer',
 jsonb_build_object('movie','G0 recovery','cinema','G0 Cinema','showtime',$2::text,'seats','A2','booking_id',$1::text,'price',100000,'currency','VND'))`,[paid.id,showtime]);
 await db.exec('COMMIT');
 const legacyColumns=await inventory(db);
 const legacyFingerprint=await fingerprint(db,legacyColumns);
 const legacyDefinitions=await definitions(db);
 const legacy=await backup(db,'before-upgrade');
 evidence.legacyBackup={bytes:legacy.bytes,sha256:legacy.sha256};
 await check('restore populated pre-upgrade backup into separate engine',async()=>{
   const restored=await open({loadDataDir:legacy.blob});
   assert.deepEqual(await fingerprint(restored,legacyColumns),legacyFingerprint);
   assert.deepEqual(await definitions(restored),legacyDefinitions);
 });
 await check('rehearse V3-V5 only on isolated legacy database',async()=>{
   for(const source of sql.slice(2))await db.exec(source);
   assert.equal((await row(db,"SELECT count(*)::int n FROM pg_tables WHERE schemaname='movie_app'")).n,42);
   assert.deepEqual(await fingerprint(db,legacyColumns),legacyFingerprint);
 });
 await check('legacy settings/backfill preserve deadlines and purchase/Ticket identity',async()=>{
  for(const original of bookings){
   const after=await row(db,'SELECT * FROM movie_app.bookings WHERE id=$1',[original.id]);
   assert.equal(Number(after.captured_max_seats),10);assert.equal(Number(after.captured_hold_minutes),10);
   assert.equal(Number(after.captured_refund_minutes),180);assert.match(after.settings_provenance,/LEGACY.*TRANSITION_180/);
   assert.equal(+new Date(after.hold_expires_at),+new Date(original.hold_expires_at));
  }
  assert.equal((await row(db,'SELECT count(*)::int n FROM movie_app.tickets WHERE booking_id=$1',[paid.id])).n,1);
 });
 const currentColumns=await inventory(db);
 const currentFingerprint=await fingerprint(db,currentColumns);
 const currentDefinitions=await definitions(db);
 const current=await backup(db,'before-next-migration');
 evidence.currentBackup={bytes:current.bytes,sha256:current.sha256};
 await check('next-migration fault rolls back DDL and data atomically',async()=>{
   await db.exec('BEGIN');
   try{
    await db.exec('CREATE TABLE movie_app.g0_fault_probe(id int PRIMARY KEY)');
    await db.query('SELECT movie_app.change_system_settings($1,1,12,8,7,180)',[admin]);
    await assert.rejects(()=>db.exec('SELECT 1/0'),/division by zero/);
   }finally{await db.exec('ROLLBACK');}
   assert.equal((await row(db,"SELECT to_regclass('movie_app.g0_fault_probe') name")).name,null);
   assert.deepEqual(await fingerprint(db,currentColumns),currentFingerprint);
   assert.deepEqual(await definitions(db),currentDefinitions);
 });
 await check('restore current baseline into separate engine with all data/guards',async()=>{
  const restored=await open({loadDataDir:current.blob});
  assert.deepEqual(await fingerprint(restored,currentColumns),currentFingerprint);
  assert.deepEqual(await definitions(restored),currentDefinitions);
  assert.equal((await row(restored,"SELECT count(*)::int n FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='movie_app' AND c.relkind='r' AND c.relrowsecurity")).n,42);
  await assert.rejects(()=>restored.query('SELECT movie_app.change_system_settings($1,1,0,10,15,180)',[admin]),/check constraint/);
  assert.equal((await row(restored,'SELECT remaining_admissions FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[paid.id])).remaining_admissions,1);
 });
 await check('rollback rehearsal restores old schema and can upgrade again',async()=>{
  // Full isolated replacement from verified backup, never a destructive live down script.
  const rollback=await open({loadDataDir:legacy.blob});
  assert.deepEqual(await fingerprint(rollback,legacyColumns),legacyFingerprint);
  assert.equal((await row(rollback,"SELECT to_regclass('movie_app.refund_requests') name")).name,null);
  for(const source of sql.slice(2))await rollback.exec(source);
  assert.deepEqual(await fingerprint(rollback,legacyColumns),legacyFingerprint);
 });
 evidence.originalTableFingerprints=legacyFingerprint;
 console.log(`${results.length} isolated recovery checks passed; no live restore/provider/RPO/RTO claim.`);
}catch(error){results.push({name:'FAILED',status:'FAIL',message:error.message});process.exitCode=1;console.error(error.message);}
finally{
 for(const db of databases)await db.close();
 await writeFile(`${output}/results.json`,JSON.stringify(evidence,null,2)+'\n');
}
