import {ClientFunction,Selector} from 'testcafe';
const base=process.env.FRONTEND_URL,ids=process.env.G6_SHOWTIMES.split(',');
const button=text=>Selector('button').withExactText(text);
const read=ClientFunction(id=>fetch('/api/v1/bookings/'+id).then(r=>r.json()));
const reload=ClientFunction(()=>window.location.reload());
async function fixtureCall(path,body){
 const response=await fetch('http://127.0.0.1:18089'+path,{method:body?'POST':'GET',headers:{Authorization:'Bearer g6-browser-fixture','Content-Type':'application/json'},body:body?JSON.stringify(body):undefined});
 if(!response.ok)throw new Error('Fixture control failed');return response.json();
}
async function checkout(t,index){
 await t.navigateTo(`${base}/login?returnTo=${encodeURIComponent('/seat-selection?showtime='+ids[index])}`)
  .typeText(Selector('input[type="email"]'),process.env.G6_CUSTOMER_EMAIL).typeText(Selector('input[type="password"]'),'G5BrowserTests2026!')
  .click(Selector('button[type="submit"]')).expect(Selector('h1').innerText).eql('G5 film');
 await t.click(Selector('.seat-selection-seat').withExactText('E1')).click(Selector('.seat-selection-seat').withExactText('E2')).click(button('Confirm seats'))
  .click(Selector('a').withExactText('Resume Booking')).expect(button('Pay captured seat total').hasAttribute('disabled')).notOk();
 const id=await ClientFunction(()=>new URLSearchParams(location.search).get('booking'))();
 return {id,hold:(await read(id)).hold};
}
fixture('G6 real backend, PostgreSQL, external fake provider').page(base);
test('Seat-only payment QR and success survive reload with one Ticket',async t=>{
 const {id,hold}=await checkout(t,0);
 await t.expect(hold.total).eql('200000.00').expect(Selector('input[autocomplete="cc-number"]').exists).notOk()
  .expect(Selector('select[aria-label="Payment method"]').innerText).contains('Fake payment').click(button('Pay captured seat total'))
  .expect(Selector('svg title').withText('Fake Payment Attempt QR').exists).ok();
 const attempt=await Selector('[data-testid="attempt-id"]').innerText;
 await reload();await t.expect(Selector('[data-testid="attempt-id"]').innerText).eql(attempt);
 await fixtureCall(`/orders/${attempt}/outcome`,{status:'SUCCESS'});
 await t.click(button('Check payment status')).expect(Selector('a').withText('View Ticket and QR').exists).ok();
 await t.expect((await read(id)).hold.deadline).eql(hold.deadline).click(Selector('a').withText('View Ticket and QR'))
  .expect(Selector('.account-ticket').count).eql(1).expect(Selector('.ticket-qr svg').exists).ok();
 await t.takeScreenshot('g6-confirmed-ticket.png');
});
test('FAILED retries a new Attempt on the same hold; UNKNOWN protects and later recovers',async t=>{
 const {id,hold}=await checkout(t,1);await fixtureCall('/fixture/next',{status:'FAILED'});
 await t.click(button('Pay captured seat total')).click(button('Check payment status')).expect(button('Retry payment').exists).ok();
 const failed=await Selector('[data-testid="attempt-id"]').innerText;
 await fixtureCall('/fixture/next',{status:'UNKNOWN'});await t.click(button('Retry payment')).click(button('Check payment status'));
 const retry=await Selector('[data-testid="attempt-id"]').innerText;
 await t.expect(retry).notEql(failed).expect(Selector('h2').withText('Payment UNKNOWN').exists).ok();
 await reload();await t.expect(Selector('[data-testid="attempt-id"]').innerText).eql(retry).expect((await read(id)).hold.deadline).eql(hold.deadline);
 await fixtureCall(`/orders/${retry}/outcome`,{status:'SUCCESS'});
 await t.click(button('Check payment status')).expect(Selector('a').withText('View Ticket and QR').exists).ok();
});
test('Lost Pay response and reload recover the single persisted Attempt',async t=>{
 const {id}=await checkout(t,2);
 await ClientFunction(()=>{const original=window.fetch.bind(window);let lose=true;window.fetch=(...args)=>original(...args).then(response=>{
  if(lose&&String(args[0]).endsWith('/payment-attempts')&&args[1]?.method==='POST'){lose=false;throw new TypeError('Lost after commit');}return response;});})();
 await t.click(button('Pay captured seat total')).expect(Selector('[role="alert"]').exists).ok();
 const before=await fixtureCall('/fixture/stats');const order=before.orders.find(o=>o.bookingId===id);
 await reload();await t.expect(Selector('[data-testid="attempt-id"]').innerText).eql(order.attemptId);
 const after=await fixtureCall('/fixture/stats');await t.expect(after.orders.filter(o=>o.bookingId===id).length).eql(1).expect(after.creates).eql(before.creates);
});
