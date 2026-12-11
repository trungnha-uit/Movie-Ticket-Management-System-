import {spawn,execFileSync} from 'node:child_process';
import {mkdir,open,readFile,writeFile} from 'node:fs/promises';
import {fileURLToPath} from 'node:url';
import {join} from 'node:path';
import {randomUUID} from 'node:crypto';
import {prepareTestCafeRuntime} from './testcafe-runtime.mjs';
import {startFakePaymentProvider} from './fake-payment-provider.mjs';

await prepareTestCafeRuntime();
const {default:createTestCafe}=await import('testcafe');
const root=fileURLToPath(new URL('../../',import.meta.url)),output=join(root,'artifacts/g6-e2e');
await mkdir(output,{recursive:true});
const children=[],logs=[];let cafe,provider,exitStatus=1;
async function launch(command,args,cwd,env,name){
 const log=await open(join(output,name),'w');logs.push(log);
 const child=spawn(command,args,{cwd,env:{...process.env,...env},windowsHide:true,stdio:['ignore',log.fd,log.fd]});
 children.push(child);child.on('error',error=>console.error(error.message));return child;
}
async function ready(url,child){
 for(let n=0;n<160;n++){
  if(child.exitCode!==null)throw new Error('Service exited: '+output);
  try{if((await fetch(url)).ok)return;}catch{/* startup */}
  await new Promise(resolve=>setTimeout(resolve,250));
 }
 throw new Error('Service unavailable: '+url);
}
const command=(database,sql)=>execFileSync('docker',['exec','movie-ticket-g1-tests','psql','-U','g1_tests','-d',database,'-v','ON_ERROR_STOP=1','-tAc',sql],{encoding:'utf8',windowsHide:true}).trim();
const install=async(database,path)=>execFileSync('docker',['exec','-i','movie-ticket-g1-tests','psql','-U','g1_tests','-d',database,'-v','ON_ERROR_STOP=1'],{input:await readFile(join(root,path)),windowsHide:true,stdio:['pipe','ignore','pipe']});
try{
 if(!command('g1_tests',"select 1 from pg_database where datname='g6_browser_tests'"))command('g1_tests','create database g6_browser_tests');
 if(!command('g6_browser_tests',"select 1 from pg_namespace where nspname='movie_app'"))await install('g6_browser_tests','docs/database/current_db.sql');
 if(!command('g6_browser_tests',"select 1 from information_schema.columns where table_schema='movie_app' and table_name='payment_attempts' and column_name='dispatch_started_at'"))throw new Error('G6 browser DB requires reviewed V12/V13; never replay installed migrations');
 if(!command('g6_browser_tests',"select 1 from information_schema.columns where table_schema='movie_app' and table_name='ticket_validation_logs' and column_name='remaining_after'"))
  await install('g6_browser_tests','backend/src/main/resources/db/migration/V14__check_in_receipt_remaining_admissions.sql');
 if(!command('g6_browser_tests',"select 1 from information_schema.columns where table_schema='movie_app' and table_name='bookings' and column_name='counter_cinema_id'"))
  await install('g6_browser_tests','backend/src/main/resources/db/migration/V15__counter_cinema_and_whole_group.sql');
 if(!command('g6_browser_tests',"select 1 from information_schema.columns where table_schema='movie_app' and table_name='refund_requests' and column_name='decision_request_id'"))
  await install('g6_browser_tests','backend/src/main/resources/db/migration/V16__customer_refund_dispatch_and_quotes.sql');
 if(!command('g6_browser_tests',"select to_regclass('movie_app.report_booking_context')"))
  await install('g6_browser_tests','backend/src/main/resources/db/migration/V17__report_closing_and_captured_basis.sql');
 if(!command('g6_browser_tests',"select 1 from information_schema.columns where table_schema='movie_app' and table_name='bookings' and column_name='concessions'"))
  await install('g6_browser_tests','backend/src/main/resources/db/migration/V18__online_checkout_concessions.sql');
 if(!command('g6_browser_tests',"select 1 where pg_get_functiondef('movie_app.customer_refund_quote(uuid,uuid)'::regprocedure) like '%concessions_amount%'"))
  await install('g6_browser_tests','backend/src/main/resources/db/migration/V19__concession_refund_provider_quote.sql');
 if(!command('g6_browser_tests',"select to_regprocedure('movie_app.guard_manual_customer_refund()')"))
  await install('g6_browser_tests','backend/src/main/resources/db/migration/V20__manual_customer_refunds.sql');
 command('g6_browser_tests','create extension if not exists pgcrypto with schema extensions');
 const run=randomUUID();
 const seed=(await readFile(join(root,'tests/test-data/g5-browser-seed.sql'),'utf8')).replaceAll("current_database()<>'g5_browser_tests'","current_database()<>'g6_browser_tests'").replaceAll('__RUN__',run);
 command('g6_browser_tests',seed);
 command('g6_browser_tests',
`begin;
   with staff as (
     insert into movie_app.users(email,password_hash,full_name,role,status,email_verified_at)
     values('g7-staff-${run}@example.test',extensions.crypt('G5BrowserTests2026!',extensions.gen_salt('bf')),'G7 Staff','CINEMA_STAFF','ACTIVE',now())
     returning id
   )
   insert into movie_app.staff_cinema_assignments(staff_id,cinema_id,assigned_by)
   select staff.id,c.id,u.id from staff cross join movie_app.cinemas c
     join movie_app.locations l on l.id=c.location_id
     cross join movie_app.users u
     where l.code='g5-${run}' and u.email='g5-admin-${run}@example.test';
   update movie_app.cinemas c set check_in_opens_before_minutes=ceil(extract(epoch from
     ('2038-01-05T12:00:00Z'::timestamptz-clock_timestamp()))/60)+5
     from movie_app.locations l where l.id=c.location_id and l.code='g5-${run}';
   commit;`);
 command('g6_browser_tests', `update movie_app.users set password_hash=extensions.crypt('G5BrowserTests2026!',extensions.gen_salt('bf')) where email='g5-admin-${run}@example.test'`);
 process.env.G9_ADMIN_EMAIL='g5-admin-'+run+'@example.test';
 process.env.G7_STAFF_EMAIL='g7-staff-'+run+'@example.test';
 process.env.G6_CUSTOMER_EMAIL='g5-customer-'+run+'@example.test';
 process.env.G6_SHOWTIMES=command('g6_browser_tests',`select string_agg(s.id::text,',' order by starts_at) from movie_app.showtimes s join movie_app.movies m on m.id=s.movie_id where m.slug='g5-${run}'`);
 provider=await startFakePaymentProvider();
 const java=join(process.env.JAVA_HOME||'C:/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot','bin/java.exe');
 const backend=await launch(java,['-jar','target/demo-0.0.1-SNAPSHOT.jar','--spring.profiles.active=test','--server.address=127.0.0.1','--server.port=18088','--identity.frontend-url=http://127.0.0.1:15181'],join(root,'backend'),{
  TEST_DB_URL:'jdbc:postgresql://127.0.0.1:15433/g6_browser_tests',TEST_DB_USER:'g1_tests',TEST_DB_PASSWORD:'g1_tests_local_only',
  PAYMENT_FAKE_ENABLED:'true',PAYMENT_FAKE_URL:'http://127.0.0.1:18089',PAYMENT_FAKE_SECRET:provider.secret,
  PAYMENT_SEPAY_ENABLED:'false',PAYMENT_PAYPAL_ENABLED:'false',
  TICKETS_QR_KEYS:JSON.stringify({g6:Buffer.alloc(32,7).toString('base64')}),TICKETS_QR_ACTIVE_VERSION:'g6',
 },'browser-backend.log');
 await ready('http://127.0.0.1:18088/api/v1/health',backend);
 const vite=fileURLToPath(new URL('../../bin/vite.js',import.meta.resolve('vite')));
 const frontend=await launch(process.execPath,[vite,'--host','127.0.0.1','--port','15181','--strictPort'],join(root,'frontend'),{BACKEND_PROXY_URL:'http://127.0.0.1:18088',VITE_IDENTITY_API_URL:'',VITE_GOOGLE_AUTH_URL:''},'browser-frontend.log');
 await ready('http://127.0.0.1:15181/',frontend);process.env.FRONTEND_URL='http://127.0.0.1:15181';
 cafe=await createTestCafe('127.0.0.1');
 const failures=await cafe.createRunner().src(join(root,'tests/e2e/testcafe/g6-live.test.js')).browsers(process.env.PAGE_TEST_BROWSER||'chrome:headless')
  .reporter([{name:'spec'},{name:'json',output:join(output,'testcafe-results.json')}]).screenshots({path:output,takeOnFails:true})
  .run({disableNativeAutomation:true,browserInitTimeout:30000});
 if(!failures){
  const state=JSON.parse(command('g6_browser_tests',`select json_build_object('bookings',count(*),'confirmed',count(*) filter(where b.status='CONFIRMED'),'attempts',(select count(*) from movie_app.payment_attempts p where p.booking_id in (select id from movie_app.bookings where customer_id=b.customer_id)),'tickets',(select count(*) from movie_app.tickets t where t.booking_id in(select id from movie_app.bookings where customer_id=b.customer_id))) from movie_app.bookings b where b.customer_id=(select id from movie_app.users where email='g5-customer-${run}@example.test') group by b.customer_id`));
  await writeFile(join(output,'database-final-state.json'),JSON.stringify({run,...state,providerCreates:provider.stats.creates},null,2));
  if(state.bookings!==4||state.confirmed!==3||state.attempts!==5||state.tickets!==3||provider.stats.creates!==5||provider.stats.refunds!==0)throw new Error('Unexpected browser/native DB state');
  const counter = JSON.parse(command('g6_browser_tests',`
    select json_build_object('receipts', count(distinct c.id), 'tickets', count(distinct t.id),
        'admissions', max(t.admitted_count), 'audit', count(distinct a.id), 'collections', count(distinct f.id))
    from movie_app.bookings b join movie_app.users u on u.id=b.created_by_staff_id
    join movie_app.cash_receipts c on c.booking_id=b.id join movie_app.tickets t on t.booking_id=b.id
    join movie_app.ticket_validation_logs a on a.ticket_id=t.id and a.result='ACCEPTED'
    join movie_app.financial_events f on f.cash_receipt_id=c.id where u.email='g7-staff-${run}@example.test'
  `));
  if(counter.receipts!==1||counter.tickets!==1||counter.admissions!==2||counter.audit!==1||counter.collections!==1)
   throw new Error('Unexpected counter receipt, Ticket or admission state');
  await writeFile(join(output,'counter-final-state.json'),JSON.stringify(counter,null,2));
  const refunded = JSON.parse(command('g6_browser_tests', `
    select json_build_object('requests',count(distinct r.id),'refunded',sum(r.amount),'facts',count(distinct f.id))
    from movie_app.refund_requests r join movie_app.users u on u.id=r.customer_id
    join movie_app.financial_events f on f.booking_id=r.booking_id and f.kind='REFUND'
    where r.status='COMPLETED' and u.email='g5-customer-${run}@example.test'
  `));
  if(refunded.requests!==1 || refunded.facts!==1 || refunded.refunded!==200000) throw new Error('Unexpected G9 refund evidence');
  await writeFile(join(output,'refund-final-state.json'),JSON.stringify(refunded,null,2));
  console.log('PASS native DB reconciliation for online purchases, counter sale and one refund.');
 }
 exitStatus=failures?1:0;
}catch(error){console.error(error);}
finally{if(cafe)await cafe.close();for(const child of children.reverse())child.kill();for(const log of logs)await log.close();if(provider)await provider.close();}
process.exit(exitStatus);
