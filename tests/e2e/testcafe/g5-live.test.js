import { ClientFunction, Selector } from 'testcafe';
const base=process.env.FRONTEND_URL;
const ids=process.env.G5_SHOWTIMES.split(',');
const seat=code=>Selector('.seat-selection-seat').withExactText(code);
const button=text=>Selector('button').withExactText(text);
const read=ClientFunction(id=>fetch('/api/v1/bookings/'+id).then(r=>r.json()));
const reload=ClientFunction(()=>window.location.reload());
async function login(t,index){
 await t.navigateTo(`${base}/login?returnTo=${encodeURIComponent('/seat-selection?showtime='+ids[index])}`)
  .typeText(Selector('input[type="email"]'),process.env.G5_CUSTOMER_EMAIL)
  .typeText(Selector('input[type="password"]'),'G5BrowserTests2026!')
  .click(Selector('button[type="submit"]'))
  .expect(Selector('h1').innerText).eql('G5 film');
}
fixture('G5 real backend / native PostgreSQL').page(base);

test('Real hold respects max/deselect, reloads original deadline and explicitly ends once',async t=>{
 await login(t,0);
 await t.click(seat('E1')).click(seat('E2')).expect(seat('E3').hasAttribute('disabled')).ok()
  .click(seat('E1')).click(seat('E3')).expect(Selector('.seat-selection-seat.selected').count).eql(2)
  .click(button('Confirm seats')).expect(Selector('a').withExactText('Resume Booking').exists).ok();
 const url=await Selector('a').withExactText('Resume Booking').getAttribute('href');
 const id=new URL(url,base).searchParams.get('booking'); const first=await read(id);
 await t.expect(first.hold.total).eql('200000.00').expect(first.hold.maxSeats).eql(2);
 await reload();
 await t.expect(Selector('.seat-selection-seat.selected').count).eql(2)
  .click(Selector('a').withExactText('Resume Booking')).expect(Selector('[role="timer"]').exists).ok();
 await reload();const again=await read(id);
 await t.expect(again.hold.deadline).eql(first.hold.deadline).expect(again.hold.id).eql(first.hold.id)
  .expect(Selector('input[autocomplete="cc-number"]').exists).notOk()
  .click(button('End Booking')).expect(Selector('section[aria-label="Booking hold"]').innerText).contains('CANCELLED')
  .click(button('Refresh Booking')).expect(Selector('section[aria-label="Booking hold"]').innerText).contains('CANCELLED');
 await t.takeScreenshot('g5-real-hold.png');
});

test('Anonymous seat map offers sign in and URL seat/price cannot manufacture a hold',async t=>{
 await t.navigateTo(`${base}/seat-selection?showtime=${ids[1]}&seats=E1&price=1`)
  .expect(Selector('a').withText('Sign in to select seats').exists).ok()
  .expect(button('Confirm seats').exists).notOk();
});

test('Concurrent conflict refreshes availability and permits a fresh selection',async t=>{
 await login(t,1);await t.click(seat('E1'));
 const competing=await ClientFunction(id=>{
  return fetch('/api/v1/showtimes/'+id+'/seats').then(r=>r.json()).then(seats=>
   fetch('/api/v1/identity/csrf').then(r=>r.json()).then(csrf=>
    fetch('/api/v1/bookings/holds',{method:'POST',headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf.token,'Idempotency-Key':crypto.randomUUID()},body:JSON.stringify({showtimeId:id,seatIds:[seats.seats.find(s=>s.code==='E1').id]})}).then(r=>r.json())));
 })(ids[1]);
 await t.expect(competing.hold.status).eql('HELD').click(button('Confirm seats'))
  .expect(Selector('[role="alert"]').innerText).contains('no longer available')
  .expect(seat('E1').hasAttribute('disabled')).ok().click(seat('E2')).click(button('Confirm seats'))
  .expect(Selector('a').withExactText('Resume Booking').count).eql(2);
});

// Network uncertainty is exercised with a narrow browser fetch wrapper below, so the
// real backend still commits and the test can verify its persisted response on retry.
test('Lost response survives reload and retries the original request without another Booking',async t=>{
 await login(t,2);
 await ClientFunction(()=>{
  const original=window.fetch.bind(window);let lose=true;
  window.fetch=(...args)=>original(...args).then(response=>{
   if(lose&&String(args[0]).endsWith('/api/v1/bookings/holds')){lose=false;throw new TypeError('Simulated lost response after commit');}
   return response;});
 })();
 await t.click(seat('E1')).click(button('Confirm seats')).expect(Selector('[role="alert"]').innerText).contains('Connection lost')
  .expect(button('Retry confirmation').exists).ok();
 const before=await ClientFunction(id=>fetch('/api/v1/showtimes/'+id+'/seats').then(r=>r.json()))(ids[2]);
 await t.expect(before.holds.length).eql(1);
 await reload();await t.expect(button('Retry confirmation').exists).ok().click(button('Retry confirmation'))
  .expect(Selector('a').withExactText('Resume Booking').count).eql(1);
 const after=await ClientFunction(id=>fetch('/api/v1/showtimes/'+id+'/seats').then(r=>r.json()))(ids[2]);
 await t.expect(after.holds.length).eql(1).expect(after.holds[0].id).eql(before.holds[0].id)
  .expect(after.holds[0].deadline).eql(before.holds[0].deadline);
});
