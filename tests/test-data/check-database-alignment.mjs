import assert from 'node:assert/strict';
import {readFile,writeFile,mkdir} from 'node:fs/promises';
import {pathToFileURL} from 'node:url';
import {resolve} from 'node:path';

// Install the isolated engine separately; do not change application dependencies.
// npm install --prefix artifacts/schema-validation --no-audit --no-fund --ignore-scripts @electric-sql/pglite
const engineRoot=resolve(process.env.SCHEMA_TEST_ENGINE_ROOT ?? 'artifacts/schema-validation/node_modules/@electric-sql/pglite');
const {PGlite}=await import(pathToFileURL(resolve(engineRoot,'dist/index.js')));
const {btree_gist}=await import(pathToFileURL(resolve(engineRoot,'dist/contrib/btree_gist.js')));
const migrationNames=['V1__movie_ticket_schema.sql','V2__account_suspense_status.sql',
  'V3__versioned_settings_and_counter_sales.sql','V4__refunds_and_admission_rights.sql','V5__reporting_and_retention_evidence.sql',
  'V6__finite_settings_timestamps.sql','V7__email_change_operations.sql','V8__catalog_time_and_archived_screening_guards.sql','V9__showtime_versions_and_unused_inventory.sql','V10__showtime_purchase_serialization.sql','V11__screening_revision_references.sql','V12__payment_dispatch_evidence.sql','V13__original_vnd_system_reversal.sql','V14__check_in_receipt_remaining_admissions.sql','V15__counter_cinema_and_whole_group.sql','V16__customer_refund_dispatch_and_quotes.sql','V17__report_closing_and_captured_basis.sql','V18__online_checkout_concessions.sql','V19__concession_refund_provider_quote.sql','V20__manual_customer_refunds.sql'];
let db=new PGlite({extensions:{btree_gist}});
const results=[];
const one=async(sql,args=[]) => (await db.query(sql,args)).rows[0];
async function transaction(action) {await db.exec('BEGIN');try{const result=await action();await db.exec('COMMIT');return result;}catch(e){await db.exec('ROLLBACK');throw e;}}
async function check(name,action){await action();results.push({name,status:'PASS'});console.log('PASS',name);}
async function rejects(sql,args=[],pattern){await assert.rejects(()=>db.query(sql,args),pattern);}
let seq=0;
async function fixture({start="clock_timestamp()+interval '4 hours'",seatCount=12}={}) {
  const suffix=++seq;
  const actor=async(role)=> (await one(`INSERT INTO movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
    VALUES($1,'fixture-hash','Fixture',$2,'ACTIVE',now()) RETURNING id`,[`${role.toLowerCase()}-${suffix}@example.test`,role])).id;
  const admin=await actor('ADMIN'), customer=await actor('CUSTOMER'), staff=await actor('CINEMA_STAFF');
  const location=(await one(`INSERT INTO movie_app.locations(name,code) VALUES('Fixture',$1) RETURNING id`,['loc-'+suffix])).id;
  const cinema=(await one(`INSERT INTO movie_app.cinemas(location_id,name,address,check_in_opens_before_minutes,check_in_closes_after_minutes)
    VALUES($1,'Fixture','Test only',600,60) RETURNING id`,[location])).id;
  const layout=(await one(`INSERT INTO movie_app.seat_layouts(name) VALUES($1) RETURNING id`,['layout-'+suffix])).id;
  const hall=(await one(`INSERT INTO movie_app.halls(cinema_id,seat_layout_id,name) VALUES($1,$2,'Test hall') RETURNING id`,[cinema,layout])).id;
  for(let n=1;n<=seatCount;n++) await one(`WITH pos AS (INSERT INTO movie_app.seat_layout_positions
    (seat_layout_id,seat_code,row_label,column_number,position_x,position_y) VALUES($1,$2,'A',$3::integer,$3::integer,0) RETURNING id)
    INSERT INTO movie_app.seats(hall_id,seat_layout_id,seat_layout_position_id,seat_code) SELECT $4,$1,id,$2 FROM pos RETURNING id`,[layout,'A'+n,n,hall]);
  const movie=(await one(`INSERT INTO movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url)
    VALUES($1,'Fixture','Test only',120,'P','fixture://poster') RETURNING id`,['movie-'+suffix])).id;
  const showtime=(await one(`INSERT INTO movie_app.showtimes(movie_id,hall_id,starts_at,base_price)
    VALUES($1,$2,${start},100) RETURNING id`,[movie,hall])).id;
  const seats=(await db.query('SELECT id FROM movie_app.seats WHERE hall_id=$1 ORDER BY seat_code',[hall])).rows.map(x=>x.id);
  await db.query(`INSERT INTO movie_app.showtime_seats(showtime_id,hall_id,seat_id) SELECT $1,$2,id FROM movie_app.seats WHERE hall_id=$2`,[showtime,hall]);
  return {admin,customer,staff,cinema,hall,movie,showtime,seats};
}
async function hold(f,seats,{counter=false,cash=false}={}) {
  return transaction(async()=>{
    const b=await one(`INSERT INTO movie_app.bookings(customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount,
      channel,buyer_name,created_by_staff_id,counter_payment_method)
      VALUES($1,$2,$3,now(),now()+interval '10 minutes',$4,$5,$6,$7,$8) RETURNING *`,
      [counter?null:f.customer,f.showtime,seats.length,seats.length*100,counter?'COUNTER':'ONLINE',counter?'Walk-in':null,counter?f.staff:null,counter?(cash?'CASH':'BANK_TRANSFER'):null]);
    for(const seat of seats) await db.query('INSERT INTO movie_app.booking_seats VALUES($1,$2,$3,100)',[b.id,f.showtime,seat]);
    await db.query(`UPDATE movie_app.showtime_seats SET state='HELD',booking_id=$1,hold_expires_at=$2 WHERE showtime_id=$3 AND seat_id=ANY($4::uuid[])`,[b.id,b.hold_expires_at,f.showtime,seats]);
    return b;
  });
}
async function confirm(f,b,{cash=false,live=false,fx=false}={}) {
  return transaction(async()=>{
    let payment;
    if(cash) await db.query(`INSERT INTO movie_app.cash_receipts(booking_id,staff_id,request_id,amount,currency,environment)
      VALUES($1,$2,gen_random_uuid(),$3,'VND',$4)`,[b.id,f.staff,b.total_amount,live?'LIVE':'TEST']);
    else {
      payment=await one(`INSERT INTO movie_app.payment_attempts(booking_id,provider,provider_environment,payment_method,
        provider_reference,amount,currency,provider_amount,provider_currency,exchange_rate,exchange_rate_source,exchange_rate_quoted_at,status,is_active)
        VALUES($1,$2,$3,$4,gen_random_uuid()::text,$5,'VND',$6,$7,$8,$9,case when $9::text is null then null else now() end,'SUCCESS',false) RETURNING *`,
        [b.id,fx?'PAYPAL':live?'SEPAY':'FAKE',fx?'SANDBOX':live?'LIVE':'TEST',fx?'CARD':live?'BANK_TRANSFER':'FAKE',b.total_amount,
          fx?(Number(b.total_amount)*0.00017).toFixed(2):b.total_amount,fx?'USD':'VND',fx?'0.00017':'1',fx?'test quote':null]);
      await db.query(`INSERT INTO movie_app.payment_events(payment_attempt_id,event_type,reported_status,verification_status,
        reported_reference,reported_amount,reported_currency,provider_occurred_at,processed_at)
        VALUES($1,'CALLBACK','SUCCESS','VERIFIED',$2,$3,$4,clock_timestamp(),clock_timestamp())`,[payment.id,payment.provider_reference,payment.provider_amount,payment.provider_currency]);
    }
    await db.query(`UPDATE movie_app.bookings SET status='CONFIRMED',confirmed_at=now() WHERE id=$1`,[b.id]);
    await db.query(`UPDATE movie_app.showtime_seats SET state='BOOKED',hold_expires_at=NULL WHERE booking_id=$1`,[b.id]);
    const ticket=await one(`INSERT INTO movie_app.tickets(booking_id,qr_token_hash,qr_token_ciphertext,qr_key_version,customer_name_snapshot,ticket_details_snapshot)
      VALUES($1::uuid,gen_random_uuid()::text,decode('01','hex'),'fixture','Fixture',
        jsonb_build_object('movie','Fixture','cinema','Fixture','showtime',$2::text,'seats','fixture','booking_id',$1::text,'price',$3::numeric,'currency','VND')) RETURNING *`,[b.id,f.showtime,b.total_amount]);
    return {payment,ticket};
  });
}
async function refund(f,b,seats,key) {return (await one(`SELECT movie_app.request_customer_refund($1,$2,$3,$4::uuid[],'Fixture reason') id`,[f.customer,b.id,key,seats])).id;}
async function readSql(name){return readFile('backend/src/main/resources/db/migration/'+name,'utf8');}
try {
  for(const name of migrationNames) await check('apply '+name,async()=>db.exec(await readSql(name)));
  const f=await fixture();
  await check('G3 archived Movie rejects new REMOVED Showtime without Hall side effects',async()=>{
    const movie=(await one(`insert into movie_app.movies(slug,title,description,duration_minutes,age_rating,poster_url,status)
      values('g3-archived','Archived','Synthetic',60,'P','fixture://poster','ARCHIVED') returning id`)).id;
    const before=await one('select count(*)::int n from movie_app.showtimes');
    await rejects(`insert into movie_app.showtimes(movie_id,hall_id,starts_at,base_price,status)
      values($1,$2,clock_timestamp()+interval '10 days',100,'REMOVED')`,[movie,f.hall],/Archived Movie/);
    assert.deepEqual(await one('select count(*)::int n from movie_app.showtimes'),before);
  });
  await check('initial settings 10/10/15/180',async()=>{
    const row=await one('SELECT max_seats::int a,m_seat_holds::int b,m_movie_gap::int c,m_refund::int d FROM movie_app.system_setting_versions WHERE id=1');
    assert.deepEqual(row,{a:10,b:10,c:15,d:180});
  });
  await check('fractional settings rejected atomically',()=>rejects('SELECT movie_app.change_system_settings($1,1,12.5,10,15,180)',[f.admin],/check constraint/));
  await check('Customer cannot change settings',()=>rejects('SELECT movie_app.change_system_settings($1,1,12,10,15,180)',[f.customer],/ADMIN/));
  await check('composite foreign keys retained',async()=>{
    assert.equal((await one(`SELECT cardinality(conkey) n FROM pg_constraint WHERE conname='showtime_seats_booking_selection'`)).n,3);
  });
  const b=await hold(f,f.seats.slice(0,5));
  await check('G1 time overflow rolls back the entire Showtime creation',async()=>{
    const before=await one('SELECT count(*)::int n FROM movie_app.showtimes');
    await rejects(`INSERT INTO movie_app.showtimes(movie_id,hall_id,starts_at,base_price)
      VALUES($1,$2,'294276-12-31 23:59:59+00',100)`,[f.movie,f.hall],/out of range/);
    assert.deepEqual(await one('SELECT count(*)::int n FROM movie_app.showtimes'),before);
  });
  await check('G1 settings timestamp rejects infinity',()=>rejects(`INSERT INTO movie_app.system_setting_versions
    (max_seats,m_seat_holds,m_movie_gap,m_refund,source,effective_at)
    VALUES(10,10,15,180,'INITIAL_OWNER_POLICY','infinity')`,[],/settings_finite_effective_at/));
  const paid=await confirm(f,b);
  await check('captured purchase and Ticket are consistent',async()=>assert.equal((await one('SELECT remaining_admissions FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[b.id])).remaining_admissions,5));
  await check('G7 partial entry, excess, final entry and immutable replay receipt',async()=>{
    const group=await fixture();
    const booking=await hold(group,group.seats.slice(0,5));
    const {ticket}=await confirm(group,booking);
    const enter=(key,count,hash=ticket.qr_token_hash,staff=group.staff,showtime=group.showtime)=>one(
      'select result, admitted_count, remaining_after, scanned_at from movie_app.check_in_ticket($1,$2,$3,$4,$5)',
      [key,hash,staff,showtime,count]);
    assert.equal((await enter(crypto.randomUUID(),1,'unknown')).result,'INVALID_QR');
    assert.equal((await enter(crypto.randomUUID(),1,ticket.qr_token_hash,group.staff,f.showtime)).result,'WRONG_SHOWTIME');
    assert.equal((await enter(crypto.randomUUID(),0)).result,'INVALID_COUNT');
    await assert.rejects(()=>enter(crypto.randomUUID(),1,ticket.qr_token_hash,group.customer),/CINEMA_STAFF/);
    const firstKey=crypto.randomUUID();
    const first=await enter(firstKey,3);
    assert.equal(first.result,'ACCEPTED');
    assert.equal(first.remaining_after,2);
    assert.equal((await enter(crypto.randomUUID(),3)).result,'EXCEEDS_REMAINING');
    const final=await enter(crypto.randomUUID(),2);
    assert.equal(final.result,'ACCEPTED');
    assert.equal(final.remaining_after,0);
    assert.deepEqual(await enter(firstKey,3),first);
    await assert.rejects(()=>enter(firstKey,2),/payload conflict/);
    assert.equal((await enter(crypto.randomUUID(),1)).result,'FULLY_USED');
    assert.equal((await one("select count(*)::int n from movie_app.showtime_seats where booking_id=$1 and state='BOOKED'",[booking.id])).n,5);
    assert.equal((await one("select count(*)::int n from movie_app.ticket_validation_logs where ticket_id=$1 and result='ACCEPTED'",[ticket.id])).n,2);
  });
  await check('G7 Cinema-specific close rejects a new group while the old receipt replays',async()=>{
    const short=await fixture({start:"clock_timestamp()+interval '5 seconds'",seatCount:2});
    const booking=await hold(short,short.seats);
    const {ticket}=await confirm(short,booking);
    await db.query('update movie_app.cinemas set check_in_closes_after_minutes=0 where id=$1',[short.cinema]);
    const enter=key=>one('select result, remaining_after, scanned_at from movie_app.check_in_ticket($1,$2,$3,$4,1)',
      [key,ticket.qr_token_hash,short.staff,short.showtime]);
    const key=crypto.randomUUID();
    const original=await enter(key);
    assert.equal(original.result,'ACCEPTED');
    const {delay}=await one('select greatest(0,ceil(extract(epoch from (starts_at-clock_timestamp()))*1000))::int delay from movie_app.showtimes where id=$1',[short.showtime]);
    await new Promise(resolve=>setTimeout(resolve,delay+30));
    assert.equal((await enter(crypto.randomUUID())).result,'CHECK_IN_TOO_LATE');
    assert.deepEqual(await enter(key),original);
    assert.equal((await one('select admitted_count from movie_app.tickets where id=$1',[ticket.id])).admitted_count,1);
    await rejects('update movie_app.cinemas set check_in_closes_after_minutes=-1 where id=$1',[short.cinema],/check constraint/);
    await rejects('update movie_app.cinemas set check_in_opens_before_minutes=null where id=$1',[short.cinema],/not-null constraint/);
  });
  const key=(await one('SELECT gen_random_uuid() id')).id;
  const refundId=await refund(f,b,f.seats.slice(0,2),key);
  await check('partial refund blocks admissions but keeps seats BOOKED',async()=>{
    assert.equal((await one('SELECT remaining_admissions FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[b.id])).remaining_admissions,3);
    assert.equal((await one("SELECT count(*)::int n FROM movie_app.showtime_seats WHERE booking_id=$1 AND state='BOOKED'",[b.id])).n,5);
  });
  await check('refund replay returns same request',async()=>assert.equal(await refund(f,b,f.seats.slice(0,2),key),refundId));
  await check('refund key conflict rejected',()=>assert.rejects(()=>refund(f,b,[f.seats[2]],key),/payload/));
  await check('overlapping refund seat reservation rejected',()=>assert.rejects(()=>refund(f,b,[f.seats[0]],(crypto.randomUUID())),/duplicate key/));
  await check('approval does not release seats',async()=>{
    await db.query("UPDATE movie_app.refund_requests SET status='APPROVED',decided_by=$2,decision_reason='Approved fixture' WHERE id=$1",[refundId,f.admin]);
    assert.equal((await one("SELECT count(*)::int n FROM movie_app.showtime_seats WHERE booking_id=$1 AND state='BOOKED'",[b.id])).n,5);
  });
  await check('completion without provider proof rejected',()=>rejects("UPDATE movie_app.refund_requests SET status='COMPLETED' WHERE id=$1",[refundId],/verified provider/));
  const admissionKey=crypto.randomUUID();
  await check('unblocked group enters once',async()=>{
    const args=[admissionKey,paid.ticket.qr_token_hash,f.staff,f.showtime,3];
    assert.equal((await one('SELECT (movie_app.check_in_ticket($1,$2,$3,$4,$5)).result AS result',args)).result,'ACCEPTED');
    await one('SELECT (movie_app.check_in_ticket($1,$2,$3,$4,$5)).result AS result',args);
    assert.equal((await one('SELECT admitted_count FROM movie_app.tickets WHERE id=$1',[paid.ticket.id])).admitted_count,3);
  });
  await check('no new refund after first admission',()=>assert.rejects(()=>refund(f,b,[f.seats[3]],crypto.randomUUID()),/zero admissions/));
  await check('zero available due to block is awaiting refund',async()=>{
    const row=await one('SELECT rights_status,remaining_admissions FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[b.id]);
    assert.equal(row.rights_status,'AWAITING_REFUND');assert.equal(row.remaining_admissions,0);
    assert.equal((await one('SELECT used_at FROM movie_app.tickets WHERE id=$1',[paid.ticket.id])).used_at,null);
  });
  await check('uncertain refund keeps rights blocked',async()=>{
    await db.query("UPDATE movie_app.refund_requests SET status='UNCERTAIN' WHERE id=$1",[refundId]);
    assert.equal((await one('SELECT blocked_count FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[b.id])).blocked_count,2);
  });
  await check('empty safe-closure evidence rejected',()=>rejects("UPDATE movie_app.refund_requests SET status='CLOSED_FAILED',safe_closure_evidence='{}' WHERE id=$1",[refundId],/Safe closure/));
  const reversal=(await one(`INSERT INTO movie_app.payment_reversals(payment_attempt_id,refund_request_id,operation_type,reason,amount,currency,status)
    VALUES($1,$2,'REFUND','Fixture',200,'VND','PENDING') RETURNING id`,[paid.payment.id,refundId])).id;
  await check('verified completion releases exactly refunded seats',async()=>{
    await transaction(async()=>{
      await db.query(`UPDATE movie_app.payment_reversals SET status='SUCCESS',verified_at=clock_timestamp(),provider_occurred_at=clock_timestamp(),
        provider_reference='refund-fixture',verification_evidence='{"authenticated":true}' WHERE id=$1`,[reversal]);
      await db.query("UPDATE movie_app.refund_requests SET status='COMPLETED' WHERE id=$1",[refundId]);
    });
    const row=await one('SELECT * FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[b.id]);
    assert.equal(row.admitted_count,3);assert.equal(row.refunded_count,2);assert.equal(row.blocked_count,0);assert.equal(row.rights_status,'USED');
    assert.equal((await one("SELECT count(*)::int n FROM movie_app.showtime_seats WHERE booking_id=$1",[b.id])).n,3);
  });
  const resale=await hold(f,f.seats.slice(0,2));
  await check('refund completion replay does not release new owner',async()=>{
    await db.query("UPDATE movie_app.refund_requests SET status='COMPLETED' WHERE id=$1",[refundId]);
    assert.equal((await one('SELECT count(*)::int n FROM movie_app.showtime_seats WHERE booking_id=$1',[resale.id])).n,2);
  });
  await check('counter creation denied without Cinema assignment',()=>assert.rejects(()=>hold(f,[f.seats[5]],{counter:true,cash:true}),/assigned/));
  await db.query('INSERT INTO movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by) VALUES($1,$2,$3)',[f.staff,f.cinema,f.admin]);
  const cash=await hold(f,[f.seats[5]],{counter:true,cash:true});
  await check('counter cash uses separate receipt, no fake payment',async()=>{
    await confirm(f,cash,{cash:true});
    assert.equal((await one('SELECT count(*)::int n FROM movie_app.payment_attempts WHERE booking_id=$1',[cash.id])).n,0);
    assert.equal((await one('SELECT admitted_count FROM movie_app.tickets WHERE booking_id=$1',[cash.id])).admitted_count,0);
  });
  await check('G9 disjoint refunds allocate exactly the captured provider minor units', async()=>{
    const fx=await fixture({seatCount:3});
    const booking=await hold(fx,fx.seats);
    const {payment}=await confirm(fx,booking,{fx:true});
    let cents=0;
    for(const seat of fx.seats){
      const request=await refund(fx,booking,[seat],crypto.randomUUID());
      const original=await one('select amount from movie_app.refund_requests where id=$1',[request]);
      assert.equal(Number(original.amount),100);
      const quote=await one('select movie_app.customer_refund_quote($1,$2)*100 as cents',[request,payment.id]);
      cents+=Number(quote.cents);
    }
    assert.equal(cents,5);
  });
  await check('G8 Counter cash and audit cannot commit partial completion',async()=>{
    const counter=await fixture({start:"clock_timestamp()-interval '5 minutes'",seatCount:2});
    await db.query('insert into movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by) values($1,$2,$3)',
      [counter.staff,counter.cinema,counter.admin]);
    const booking=await hold(counter,counter.seats,{counter:true,cash:true});
    assert.equal(booking.counter_cinema_id,counter.cinema);
    await rejects("insert into movie_app.cash_receipts(booking_id,staff_id,request_id,amount,currency,environment) values($1,$2,gen_random_uuid(),$3,'VND','TEST')",
      [booking.id,counter.staff,booking.total_amount],/completed purchase must commit together/);
    const {ticket}=await confirm(counter,booking,{cash:true});
    const args=[crypto.randomUUID(),ticket.qr_token_hash,counter.staff,counter.showtime];
    await rejects('select * from movie_app.check_in_ticket($1,$2,$3,$4,1)',args,/whole purchased group/);
    assert.equal((await one('select admitted_count from movie_app.tickets where id=$1',[ticket.id])).admitted_count,0);
    const done=await one('select * from movie_app.check_in_ticket($1,$2,$3,$4,2)',args);
    assert.equal(done.admitted_count,2);
    assert.equal(done.remaining_after,0);
  });
  await check('Admin profile mutation rejected',()=>rejects("UPDATE movie_app.users SET full_name='changed' WHERE id=$1",[f.admin],/Customer-only/));
  await check('Admin password-reset token rejected',()=>rejects(`INSERT INTO movie_app.password_reset_tokens(user_id,verified_email_snapshot,token_hash,expires_at)
    SELECT id,email,'admin-token',now()+interval '30 minutes' FROM movie_app.users WHERE id=$1`,[f.admin],/active Customer/));
  await check('Customer password-reset token permitted',()=>db.query(`INSERT INTO movie_app.password_reset_tokens(user_id,verified_email_snapshot,token_hash,expires_at)
    SELECT id,email,'customer-token',now()+interval '29 minutes' FROM movie_app.users WHERE id=$1`,[f.customer]));
  await check('old snapshots unchanged after config update',async()=>{
    await db.query('SELECT movie_app.change_system_settings($1,1,12,5,7,60)',[f.admin]);
    const row=await one('SELECT captured_max_seats::int m,captured_hold_minutes::int h,captured_refund_minutes::int r FROM movie_app.bookings WHERE id=$1',[b.id]);
    assert.deepEqual(row,{m:10,h:10,r:180});
    const newer=await hold(f,[f.seats[6]]);
    assert.equal(Number(newer.captured_max_seats),12);assert.equal(Number(newer.captured_hold_minutes),5);assert.equal(Number(newer.captured_refund_minutes),60);
  });
  await check('setting version stale update rejected',()=>rejects('SELECT movie_app.change_system_settings($1,1,12,5,7,60)',[f.admin],/version conflict/));
  const live=await hold(f,[f.seats[7]]);const livePaid=await confirm(f,live,{live:true});
  const priorMonth=(await one("SELECT (date_trunc('month',clock_timestamp() AT TIME ZONE 'Asia/Ho_Chi_Minh')-interval '1 month')::date::text m")).m;
  await db.query(`UPDATE movie_app.payment_events SET provider_occurred_at=$2::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh' WHERE payment_attempt_id=$1`,[livePaid.payment.id,priorMonth]);
  async function recognize(p,booking) {return db.query(`INSERT INTO movie_app.financial_events(booking_id,cinema_id,kind,payment_attempt_id,payment_event_id,
      amount_vnd,payment_method,environment,occurred_at,verified_at)
      SELECT $1,$2,'COLLECTION',p.id,e.id,p.amount,p.payment_method,p.provider_environment,e.provider_occurred_at,clock_timestamp()
      FROM movie_app.payment_attempts p JOIN movie_app.payment_events e ON e.payment_attempt_id=p.id WHERE p.id=$3`,[booking,f.cinema,p]);}
  await check('BM22 allocates trusted provider date, not receipt date',async()=>{
    await recognize(livePaid.payment.id,live.id);
    assert.equal((await one("SELECT original_month::text m FROM movie_app.report_allocations WHERE report_kind='BM22'")).m,priorMonth);
  });
  await check('test sources excluded from actual report allocations',async()=>{
    await recognize(paid.payment.id,b.id);
    assert.equal((await one('SELECT count(*)::int n FROM movie_app.report_allocations a JOIN movie_app.financial_events f ON f.id=a.financial_event_id WHERE f.environment<>\'LIVE\'')).n,0);
  });
  await check('actual popularity counts accepted people and excludes test admissions', async () => {
    await db.query(`INSERT INTO movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by)
      VALUES($1,$2,$3) ON CONFLICT(staff_id) DO NOTHING`, [f.staff,f.cinema,f.admin]);
    const key=crypto.randomUUID();
    for(let retry=0;retry<2;retry++) await one('select * from movie_app.check_in_ticket($1,$2,$3,$4,1)',
      [key,livePaid.ticket.qr_token_hash,f.staff,f.showtime]);
    const actual=await one('select sum(admitted_count)::int n from movie_app.actual_movie_admissions where movie_id=$1',[f.movie]);
    assert.equal(actual.n,1);
  });
  await check('BM23 missing required inputs cannot close',()=>rejects('SELECT movie_app.close_report_month($1,$2,\'BM23\',$3)',[f.admin,f.cinema,priorMonth],/Missing external/));
  await db.query(`INSERT INTO movie_app.external_report_inputs(cinema_id,source_key,revision,component,amount_vnd,occurred_on,source_reference,recorded_by)
    VALUES($1,'food',1,'B',0,$2,'fixture-zero',$3)`,[f.cinema,priorMonth,f.admin]);
  await check('one explicit zero does not fill missing costs',()=>rejects('SELECT movie_app.close_report_month($1,$2,\'BM23\',$3)',[f.admin,f.cinema,priorMonth],/Missing external/));
  for(const component of ['D','E','G1','G2','G3','G4']) await db.query(`INSERT INTO movie_app.external_report_inputs
    (cinema_id,source_key,revision,component,amount_vnd,occurred_on,source_reference,recorded_by) VALUES($1,$2,1,$2,0,$3,'fixture-zero',$4)`,[f.cinema,component,priorMonth,f.admin]);
  const snapshot=(await one("SELECT movie_app.close_report_month($1,$2,'BM22',$3) id",[f.admin,f.cinema,priorMonth])).id;
  await check('BM22 final snapshot has source totals',async()=>assert.equal(Number((await one('SELECT results FROM movie_app.report_snapshots WHERE id=$1',[snapshot])).results.net),100));
  await check('closed snapshot mutation rejected',()=>rejects("UPDATE movie_app.report_snapshots SET results='{}' WHERE id=$1",[snapshot],/immutable/));
  await check('complete explicit-zero BM23 can close',()=>db.query("SELECT movie_app.close_report_month($1,$2,'BM23',$3)",[f.admin,f.cinema,priorMonth]));
  await check('closed-month external revision posts next-open adjustment once',async()=>{
    await db.query(`INSERT INTO movie_app.external_report_inputs(cinema_id,source_key,revision,supersedes_id,component,amount_vnd,occurred_on,source_reference,recorded_by)
      SELECT cinema_id,source_key,2,id,component,20,occurred_on,'fixture-correction',$2 FROM movie_app.external_report_inputs WHERE cinema_id=$1 AND source_key='food'`,[f.cinema,f.admin]);
    const row=await one("SELECT original_month::text o,recognition_month::text r,effective_on::text d,amount_vnd FROM movie_app.report_allocations WHERE adjustment_reason IS NOT NULL");
    assert.equal(row.o,priorMonth);assert.notEqual(row.r,priorMonth);assert.equal(row.d,row.r);assert.equal(Number(row.amount_vnd),20);
  });
  await check('cash collection and sandbox card keep their source scopes', async () => {
    const other=await fixture({seatCount:2});
    await db.query('INSERT INTO movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by) VALUES($1,$2,$3)',[other.staff,other.cinema,other.admin]);
    const sale=await hold(other,[other.seats[0]],{counter:true,cash:true});
    const cashSale=await confirm(other,sale,{cash:true,live:true});
    await db.query(`INSERT INTO movie_app.financial_events(booking_id,cinema_id,kind,cash_receipt_id,amount_vnd,
        payment_method,environment,occurred_at,verified_at)
      SELECT booking_id,$2,'COLLECTION',id,amount,'CASH',environment,collected_at,collected_at
      FROM movie_app.cash_receipts WHERE booking_id=$1`,[sale.id,other.cinema]);
    const cashFact=await one(`SELECT f.cinema_id,f.payment_method,f.occurred_at=c.collected_at AS exact_time,
        r.effective_on=(c.collected_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS local_day
      FROM movie_app.financial_events f JOIN movie_app.cash_receipts c ON c.id=f.cash_receipt_id
      JOIN movie_app.report_allocations r ON r.financial_event_id=f.id
      WHERE r.report_kind='BM22' and f.booking_id=$1`,[sale.id]);
    assert.deepEqual(cashFact,{cinema_id:other.cinema,payment_method:'CASH',exact_time:true,local_day:true});
    await one('select * from movie_app.check_in_ticket($1,$2,$3,$4,1)',
      [crypto.randomUUID(),cashSale.ticket.qr_token_hash,other.staff,other.showtime]);
    const card=await hold(other,[other.seats[1]]);
    const cardSale=await confirm(other,card,{fx:true});
    await recognize(cardSale.payment.id,card.id);
    await one('select * from movie_app.check_in_ticket($1,$2,$3,$4,1)',
      [crypto.randomUUID(),cardSale.ticket.qr_token_hash,other.staff,other.showtime]);
    assert.equal((await one('select sum(admitted_count)::int n from movie_app.actual_movie_admissions where movie_id=$1',[other.movie])).n,1);
    assert.equal((await one("select count(*)::int n from movie_app.actual_financial_sources where booking_id=$1",[card.id])).n,0);
  });
  await check('completed refunds use their own BM22 date and the original BM23 screening month', async () => {
    const scope=await fixture({seatCount:2});
    const order=await hold(scope,scope.seats);
    const purchased=await confirm(scope,order,{live:true});
    await db.query("update movie_app.payment_events set provider_occurred_at=$2::date::timestamp at time zone 'Asia/Ho_Chi_Minh' where payment_attempt_id=$1",
      [purchased.payment.id,priorMonth]);
    await recognize(purchased.payment.id,order.id);
    const request=await refund(scope,order,[scope.seats[0]],crypto.randomUUID());
    await db.query("update movie_app.refund_requests set status='APPROVED',decided_by=$2,decision_reason='Approved fixture' where id=$1",[request,scope.admin]);
    assert.equal((await one("select count(*)::int n from movie_app.financial_events where booking_id=$1 and kind='REFUND'",[order.id])).n,0);
    await transaction(async()=>{
      const evidence=await one(`INSERT INTO movie_app.payment_reversals(payment_attempt_id,refund_request_id,operation_type,reason,amount,currency,
        status,verified_at,provider_occurred_at,provider_reference,verification_evidence)
        VALUES($1,$2,'REFUND','Fixture',100,'VND','SUCCESS',clock_timestamp(),clock_timestamp(),'actual-fixture-refund','{"authenticated":true}')
        RETURNING id`,[purchased.payment.id,request]);
      await db.query("update movie_app.refund_requests set status='COMPLETED' where id=$1",[request]);
      await db.query(`INSERT INTO movie_app.financial_events(booking_id,cinema_id,kind,payment_attempt_id,reversal_id,
        amount_vnd,payment_method,environment,occurred_at,verified_at)
        SELECT $1,$2,'REFUND',payment_attempt_id,id,100,'BANK_TRANSFER','LIVE',provider_occurred_at,verified_at
        FROM movie_app.payment_reversals WHERE id=$3`,[order.id,scope.cinema,evidence.id]);
    });
    const revenue=(await db.query(`select original_month::text as source_month, sum(amount_vnd)::int net
      from movie_app.report_allocations where cinema_id=$1 and report_kind='BM22' group by original_month order by original_month`,[scope.cinema])).rows;
    assert.equal(revenue[0].source_month,priorMonth);
    assert.deepEqual(revenue.map(row=>row.net),[200,-100]);
    const profit=await one(`select count(distinct original_month)::int periods, sum(amount_vnd)::int a
      from movie_app.report_allocations where cinema_id=$1 and report_kind='BM23' and component='A'`,[scope.cinema]);
    assert.deepEqual(profit,{periods:1,a:100});
  });
  await check('concessions lock at payment and refund only with the last seats', async () => {
    const scope = await fixture({ seatCount: 2 });
    const order = await hold(scope, scope.seats);
    const priced = await one(`update movie_app.bookings set concessions='[{"id":"popcorn","name":"Truffle Popcorn","price":60000,"quantity":1}]',
      concessions_revision=1,total_amount=60200 where id=$1 returning *`, [order.id]);
    const paid = await confirm(scope, priced, { live: true });
    await rejects("update movie_app.bookings set concessions='[]',concessions_revision=2,total_amount=200 where id=$1",
      [order.id], /Concessions cannot change/);
    await recognize(paid.payment.id, order.id);
    const amounts = (await db.query(`select report_kind,component,a.amount_vnd::int amount from movie_app.report_allocations a
      join movie_app.financial_events f on f.id=a.financial_event_id where f.booking_id=$1 order by 1,2`, [order.id])).rows;
    assert.deepEqual(amounts.map(r => [r.report_kind, r.component, r.amount]), [['BM22','COLLECTION',60200],['BM23','A',200],['BM23','B',60000]]);
    const partial = await refund(scope, order, [scope.seats[0]], crypto.randomUUID());
    assert.equal(Number((await one('select amount from movie_app.refund_requests where id=$1',[partial])).amount),100);
    await assert.rejects(() => refund(scope, order, [scope.seats[1]], crypto.randomUUID()), /Wait for ongoing refunds/);
    await db.query("update movie_app.refund_requests set status='APPROVED',decided_by=$2,decision_reason='Approved fixture' where id=$1",[partial,scope.admin]);
    await transaction(async()=>{
      await db.query(`insert into movie_app.payment_reversals(payment_attempt_id,refund_request_id,operation_type,reason,amount,currency,
        status,verified_at,provider_occurred_at,provider_reference,verification_evidence)
        values($1,$2,'REFUND','Fixture',100,'VND','SUCCESS',clock_timestamp(),clock_timestamp(),'concession-partial','{"authenticated":true}')`, [paid.payment.id,partial]);
      await db.query("update movie_app.refund_requests set status='COMPLETED' where id=$1",[partial]);
    });
    const final = await refund(scope, order, [scope.seats[1]], crypto.randomUUID());
    const finalRequest = await one('select amount::int,concessions_amount::int from movie_app.refund_requests where id=$1',[final]);
    assert.deepEqual(finalRequest,{amount:60100,concessions_amount:60000});
    await db.query("update movie_app.refund_requests set status='APPROVED',decided_by=$2,decision_reason='Approved fixture' where id=$1",[final,scope.admin]);
    await transaction(async()=>{
      const evidence = await one(`insert into movie_app.payment_reversals(payment_attempt_id,refund_request_id,operation_type,reason,amount,currency,
        status,verified_at,provider_occurred_at,provider_reference,verification_evidence)
        values($1,$2,'REFUND','Fixture',60100,'VND','SUCCESS',clock_timestamp(),clock_timestamp(),'concession-final','{"authenticated":true}') returning id`,
        [paid.payment.id,final]);
      await db.query("update movie_app.refund_requests set status='COMPLETED' where id=$1",[final]);
      await db.query(`insert into movie_app.financial_events(booking_id,cinema_id,kind,payment_attempt_id,reversal_id,
        amount_vnd,payment_method,environment,occurred_at,verified_at)
        select $1,$2,'REFUND',payment_attempt_id,id,60100,'BANK_TRANSFER','LIVE',provider_occurred_at,verified_at
        from movie_app.payment_reversals where id=$3`,[order.id,scope.cinema,evidence.id]);
    });
    const concessionNet = await one(`select sum(a.amount_vnd)::int amount from movie_app.report_allocations a
      join movie_app.financial_events f on f.id=a.financial_event_id where f.booking_id=$1 and component='B'`,[order.id]);
    assert.equal(concessionNet.amount,0);
  });
  await check('retention migration baseline does not invent inactivity',async()=>assert.equal((await one('SELECT count(*)::int n FROM movie_app.eligible_transaction_archives')).n,0));
  await check('intentional access increments retention version',async()=>{
    const before=Number((await one('SELECT source_version FROM movie_app.transaction_retention WHERE booking_id=$1',[b.id])).source_version);
    await db.query("SELECT movie_app.record_intentional_access($1,$2,'DETAIL')",[f.admin,b.id]);
    assert.equal(Number((await one('SELECT source_version FROM movie_app.transaction_retention WHERE booking_id=$1',[b.id])).source_version),before+1);
  });
  await check('new backend tables all have RLS',async()=>assert.equal((await one(`SELECT count(*)::int n FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
    WHERE n.nspname='movie_app' AND c.relkind='r' AND NOT c.relrowsecurity`)).n,0));
  await check('old check-in overload cannot bypass refund rights',async()=>assert.equal((await one(`SELECT count(*)::int n FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='movie_app' AND p.proname='check_in_ticket'`)).n,1));
  await check('closed report period cannot reopen',()=>rejects('UPDATE movie_app.report_periods SET closed_at=NULL WHERE closed_at IS NOT NULL',[],/cannot be rewritten/));
  const larger=await fixture();const largeBooking=await hold(larger,larger.seats);const largePaid=await confirm(larger,largeBooking);
  await check('configured 12-seat purchase and 12-person admission pass',async()=>{
    const version=(await one('SELECT version_id FROM movie_app.current_system_settings')).version_id;
    await db.query('SELECT movie_app.change_system_settings($1,$2,4,5,7,60)',[larger.admin,version]);
    const row=await one('SELECT (movie_app.check_in_ticket($1,$2,$3,$4,12)).result AS result',
      [crypto.randomUUID(),largePaid.ticket.qr_token_hash,larger.staff,larger.showtime]);
    assert.equal(row.result,'ACCEPTED');
    assert.equal((await one('SELECT rights_status FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[largeBooking.id])).rights_status,'USED');
    const capped=await fixture();
    await assert.rejects(()=>hold(capped,capped.seats.slice(0,5)),/check constraint/);
    assert.equal((await one("SELECT count(*)::int n FROM movie_app.showtime_seats WHERE showtime_id=$1 AND state<>'AVAILABLE'",[capped.showtime])).n,0);
  });
  const beforeCutoff=await fixture({start:"clock_timestamp()+interval '45 minutes'"});
  const lateBooking=await hold(beforeCutoff,[beforeCutoff.seats[0]]);await confirm(beforeCutoff,lateBooking);
  await check('new refund past captured 60-minute cutoff is denied',()=>assert.rejects(()=>refund(beforeCutoff,lateBooking,[beforeCutoff.seats[0]],crypto.randomUUID()),/pre-cutoff/));
  const restoreRights=await hold(f,[f.seats[8],f.seats[9]]);await confirm(f,restoreRights);
  const rejectedId=await refund(f,restoreRights,[f.seats[8]],crypto.randomUUID());
  await check('Admin rejection restores only blocked rights without resale',async()=>{
    await db.query("UPDATE movie_app.refund_requests SET status='REJECTED',decided_by=$2,decision_reason='Declined' WHERE id=$1",[rejectedId,f.admin]);
    const rights=await one('SELECT remaining_admissions,refunded_count FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[restoreRights.id]);
    assert.equal(rights.remaining_admissions,2);assert.equal(rights.refunded_count,0);
    assert.equal((await one("SELECT count(*)::int n FROM movie_app.showtime_seats WHERE booking_id=$1 AND state='BOOKED'",[restoreRights.id])).n,2);
  });
  const fullBooking=await hold(f,f.seats.slice(10,12));const fullPaid=await confirm(f,fullBooking);
  const fullRequest=await refund(f,fullBooking,f.seats.slice(10,12),crypto.randomUUID());
  await check('full refund preserves zero actual admissions and is REFUNDED, not USED',async()=>{
    await db.query("UPDATE movie_app.refund_requests SET status='APPROVED',decided_by=$2,decision_reason='Approve full' WHERE id=$1",[fullRequest,f.admin]);
    await transaction(async()=>{
      await db.query(`INSERT INTO movie_app.payment_reversals(payment_attempt_id,refund_request_id,operation_type,reason,amount,currency,status,
        verified_at,provider_occurred_at,provider_reference,verification_evidence)
        VALUES($1,$2,'REFUND','Full fixture',200,'VND','SUCCESS',clock_timestamp(),clock_timestamp(),'full-refund-fixture','{"authenticated":true}')`,[fullPaid.payment.id,fullRequest]);
      await db.query("UPDATE movie_app.refund_requests SET status='COMPLETED' WHERE id=$1",[fullRequest]);
    });
    const r=await one('SELECT * FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[fullBooking.id]);
    assert.equal(r.rights_status,'REFUNDED');assert.equal(r.admitted_count,0);assert.equal(r.refunded_count,2);
    assert.equal((await one('SELECT used_at FROM movie_app.tickets WHERE booking_id=$1',[fullBooking.id])).used_at,null);
  });
  await check('system completion audit does not impersonate approving Admin',async()=>{
    const row=await one("SELECT actor_id,actor_kind FROM movie_app.refund_decision_audit WHERE refund_request_id=$1 AND new_status='COMPLETED'",[fullRequest]);
    assert.equal(row.actor_id,null);assert.equal(row.actor_kind,'SYSTEM');
  });
  const later=await hold(f,[f.seats[10]]);const laterPaid=await confirm(f,later,{live:true});
  await db.query(`UPDATE movie_app.payment_events SET provider_occurred_at=$2::timestamp AT TIME ZONE 'Asia/Ho_Chi_Minh' WHERE payment_attempt_id=$1`,[laterPaid.payment.id,priorMonth]);
  await check('late provider collection keeps original date and posts at next-open month start',async()=>{
    await recognize(laterPaid.payment.id,later.id);
    const row=await one(`SELECT r.original_month::text original,r.recognition_month::text recognized,r.effective_on::text effective
      FROM movie_app.report_allocations r JOIN movie_app.financial_events e ON e.id=r.financial_event_id
      WHERE e.payment_attempt_id=$1 AND r.report_kind='BM22'`,[laterPaid.payment.id]);
    assert.equal(row.original,priorMonth);assert.notEqual(row.recognized,priorMonth);assert.equal(row.effective,row.recognized);
    assert.equal(Number((await one('SELECT results FROM movie_app.report_snapshots WHERE id=$1',[snapshot])).results.net),100);
  });
  const sf=await fixture();const sb=await hold(sf,sf.seats.slice(0,2));const sp=await confirm(sf,sb);
  const sr=await refund(sf,sb,[sf.seats[0]],crypto.randomUUID());
  await db.query("UPDATE movie_app.refund_requests SET status='APPROVED',decided_by=$2,decision_reason='Approved' WHERE id=$1",[sr,sf.admin]);
  await one('SELECT (movie_app.check_in_ticket($1,$2,$3,$4,1)).result',[crypto.randomUUID(),sp.ticket.qr_token_hash,sf.staff,sf.showtime]);
  const operation=(await one(`INSERT INTO movie_app.payment_reversals(payment_attempt_id,refund_request_id,operation_type,reason,amount,currency,status)
    VALUES($1,$2,'REFUND','Safe failure fixture',100,'VND','PENDING') RETURNING id`,[sp.payment.id,sr])).id;
  await check('outstanding reversal prevents unsafe block removal',()=>rejects(`UPDATE movie_app.refund_requests SET status='CLOSED_FAILED',closure_reason='Not returned',
    safe_closure_evidence='{"no_money_returned":true,"no_operation_can_succeed":true}' WHERE id=$1`,[sr],/Outstanding/));
  await check('safe failure restores same QR rights, never makes seats available',async()=>{
    await db.query(`UPDATE movie_app.payment_reversals SET status='FAILED',verified_at=clock_timestamp(),verification_evidence='{"no_money_returned":true,"no_operation_can_succeed":true}' WHERE id=$1`,[operation]);
    await db.query(`UPDATE movie_app.refund_requests SET status='CLOSED_FAILED',closure_reason='Verified final no return',
      safe_closure_evidence='{"no_money_returned":true,"no_operation_can_succeed":true}' WHERE id=$1`,[sr]);
    assert.equal((await one('SELECT remaining_admissions FROM movie_app.ticket_admission_rights WHERE booking_id=$1',[sb.id])).remaining_admissions,1);
    assert.equal((await one("SELECT count(*)::int n FROM movie_app.showtime_seats WHERE booking_id=$1 AND state='BOOKED'",[sb.id])).n,2);
    await one('SELECT (movie_app.check_in_ticket($1,$2,$3,$4,1)).result',[crypto.randomUUID(),sp.ticket.qr_token_hash,sf.staff,sf.showtime]);
    assert.equal((await one('SELECT admitted_count FROM movie_app.tickets WHERE id=$1',[sp.ticket.id])).admitted_count,2);
    assert.equal((await one('SELECT count(*)::int n FROM movie_app.payment_reversal_events WHERE reversal_id=$1',[operation])).n,2);
  });
  await check('current_db.sql runs independently on an empty database',async()=>{
    const standalone=new PGlite({extensions:{btree_gist}});
    try {await standalone.exec(await readFile('docs/database/current_db.sql','utf8'));
      const count=(await standalone.query("SELECT count(*)::int n FROM pg_tables WHERE schemaname='movie_app'")).rows[0].n;
      assert.equal(count,(await one("SELECT count(*)::int n FROM pg_tables WHERE schemaname='movie_app'")).n);
      console.log('Schema tables:',count);
    } finally {await standalone.close();}
  });
  await check('populated V1+V2 upgrades preserve historic rules and revoke Admin reset',async()=>{
    const primary=db;db=new PGlite({extensions:{btree_gist}});
    try {
      for(const name of migrationNames.slice(0,2)) await db.exec(await readSql(name));
      const legacy=await fixture();
      const original=await transaction(async()=>{
        const row=await one(`INSERT INTO movie_app.bookings(customer_id,showtime_id,seat_count,hold_started_at,hold_expires_at,total_amount)
          VALUES($1,$2,1,now(),now()+interval '10 minutes',100) RETURNING *`,[legacy.customer,legacy.showtime]);
        await db.query('INSERT INTO movie_app.booking_seats VALUES($1,$2,$3,100)',[row.id,legacy.showtime,legacy.seats[0]]);
        await db.query("UPDATE movie_app.showtime_seats SET state='HELD',booking_id=$1,hold_expires_at=$2 WHERE showtime_id=$3 AND seat_id=$4",[row.id,row.hold_expires_at,legacy.showtime,legacy.seats[0]]);
        return row;
      });
      await db.query(`INSERT INTO movie_app.password_reset_tokens(user_id,verified_email_snapshot,token_hash,expires_at)
        SELECT id,email,'old-admin-token',now()+interval '30 minutes' FROM movie_app.users WHERE id=$1`,[legacy.admin]);
      for(const name of migrationNames.slice(2)) await db.exec(await readSql(name));
      const after=await one('SELECT * FROM movie_app.bookings WHERE id=$1',[original.id]);
      assert.equal(Number(after.captured_hold_minutes),10);assert.equal(Number(after.captured_refund_minutes),180);
      assert.match(after.settings_provenance,/LEGACY.*TRANSITION_180/);
      assert.equal(+new Date(after.hold_expires_at),+new Date(original.hold_expires_at));
      assert.notEqual((await one("SELECT revoked_at FROM movie_app.password_reset_tokens WHERE token_hash='old-admin-token'")).revoked_at,null);
      assert.equal((await one("SELECT count(*)::int n FROM movie_app.eligible_transaction_archives")).n,0);
      const captured=await one('SELECT * FROM movie_app.bookings WHERE id=$1',[original.id]);
      await db.query('SELECT movie_app.change_system_settings($1,1,12,5,7,60)',[legacy.admin]);
      // Replaying an applied migration is rejected, not treated as a new backfill.
      await assert.rejects(async()=>db.exec(await readSql(migrationNames[2])));
      await db.exec('ROLLBACK');
      assert.deepEqual(await one('SELECT * FROM movie_app.bookings WHERE id=$1',[original.id]),captured);
    } finally {await db.close();db=primary;}
  });
  console.log('All',results.length,'checks passed. No live database/provider was contacted.');
} catch(e) {
  results.push({name:'FAILED',status:'FAIL',message:e.message,detail:e.detail,where:e.where});
  console.error(e.message,e.detail??'',e.where??'');process.exitCode=1;
} finally {
  await mkdir('artifacts/schema-validation',{recursive:true});
  await writeFile('artifacts/schema-validation/results.json',JSON.stringify({engine:'PGlite isolated PostgreSQL',results,nativeConcurrencyTested:false},null,2));
  await db.close();
}
