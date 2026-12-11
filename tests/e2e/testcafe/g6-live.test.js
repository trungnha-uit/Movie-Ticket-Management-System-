import {ClientFunction,Selector} from 'testcafe';
const base=process.env.FRONTEND_URL,ids=process.env.G6_SHOWTIMES.split(',');
const button=text=>Selector('button').withExactText(text);
const purchase=Selector('.live-checkout-summary .booking-primary');
const read=ClientFunction(id=>fetch('/api/v1/bookings/'+id).then(r=>r.json()));
const getTicketQr=ClientFunction(bookingId=>fetch('/api/v1/tickets/mine').then(r=>r.json())
 .then(result=>result.tickets.find(ticket=>ticket.bookingId===bookingId).qrToken));
const reload=ClientFunction(()=>window.location.reload());
async function fixtureCall(path,body){
 const response=await fetch('http://127.0.0.1:18089'+path,{method:body?'POST':'GET',headers:{Authorization:'Bearer g6-browser-fixture','Content-Type':'application/json'},body:body?JSON.stringify(body):undefined});
 if(!response.ok)throw new Error('Fixture control failed');return response.json();
}
async function checkout(t,index,firstSeat="E1",secondSeat="E2"){
 await t.navigateTo(`${base}/login?returnTo=${encodeURIComponent('/seat-selection?showtime='+ids[index])}`)
  .typeText(Selector('input[type="email"]'),process.env.G6_CUSTOMER_EMAIL).typeText(Selector('input[type="password"]'),'G5BrowserTests2026!')
  .click(Selector('button[type="submit"]')).expect(Selector('h1').innerText).eql('G5 film');
 await t.click(Selector('.seat-selection-seat').withExactText(firstSeat)).click(Selector('.seat-selection-seat').withExactText(secondSeat))
  .click(button('Hold seats and continue to payment')).expect(purchase.exists).ok().expect(purchase.hasAttribute('disabled')).notOk();
 const id=await ClientFunction(()=>new URLSearchParams(location.search).get('booking'))();
 return {id,hold:(await read(id)).hold};
}
fixture('G6 real backend, PostgreSQL, external fake provider').page(base);
test('Payment with concessions survives reload and the first check-in displays pickup',async t=>{
 const {id,hold}=await checkout(t,0);
 await t.expect(hold.total).eql('200000.00').expect(Selector('input[autocomplete="cc-number"]').exists).notOk()
  .expect(button('End Booking').hasAttribute('disabled')).notOk()
  .click(Selector('button[aria-label="Add Truffle Popcorn"]'))
  .expect(purchase.innerText).contains('260.000')
  .expect(Selector('input[type="radio"][value="FAKE"]').checked).ok().click(purchase)
  .expect(Selector('svg title').withText('Fake Payment Attempt QR').exists).ok()
  .expect(Selector('button[aria-label="Remove one Truffle Popcorn"]').hasAttribute('disabled')).ok()
  .expect(button('End Booking').exists).notOk()
  .expect(Selector('[role="status"]').withText('Booking stays protected').exists).ok();
 const attempt=await Selector('[data-testid="attempt-id"]').innerText;
 await reload();await t.expect(Selector('[data-testid="attempt-id"]').innerText).eql(attempt);
 const simulateUnavailable = ClientFunction(enabled => {
  window.g6OriginalFetch ??= window.fetch.bind(window);
  window.fetch = enabled ? (url, init) => String(url).endsWith('/payment-attempts/refresh')
   ? Promise.resolve(new Response(JSON.stringify({message:'Ticket issuance is temporarily unavailable.'}),
    {status:503,headers:{'Content-Type':'application/json'}}))
   : window.g6OriginalFetch(url,init) : window.g6OriginalFetch;
 });
 await simulateUnavailable(true);
 await t.click(button('Check payment status'))
  .expect(Selector('[role="alert"]').innerText).contains('Ticket issuance is temporarily unavailable')
  .expect(Selector('[data-testid="attempt-id"]').innerText).eql(attempt)
  .expect(button('End Booking').exists).notOk();
 await simulateUnavailable(false);
 await fixtureCall(`/orders/${attempt}/outcome`,{status:'SUCCESS'});
 await t.click(button('Check payment status')).expect(Selector('a').withText('View Ticket and QR').exists).ok();
 await t.expect((await read(id)).hold.deadline).eql(hold.deadline).click(Selector('a').withText('View Ticket and QR'))
  .expect(Selector('.account-ticket').count).eql(1).expect(Selector('.ticket-qr svg').exists).ok()
  .expect(Selector('.account-ticket').innerText).contains('1 × Truffle Popcorn');
 await t.takeScreenshot('g6-confirmed-ticket.png');
 const token=await getTicketQr(id);
 await t.click(button('Sign out')).navigateTo(base+'/login')
  .typeText(Selector('input[type="email"]'),process.env.G7_STAFF_EMAIL)
  .typeText(Selector('input[type="password"]'),'G5BrowserTests2026!')
  .click(Selector('button[type="submit"]'))
  .expect(Selector('h1').innerText).eql('Staff overview')
  .click(Selector('a').withAttribute('href','/staff/checkin?showtime='+ids[0]))
  .typeText('#staff-qr',token).pressKey('enter')
  .expect(Selector('[role="status"]').withExactText('Ticket valid').exists).ok()
  .typeText('#staff-count','1').click(button('Confirm admission'))
  .expect(Selector('[role="status"]').withExactText('1 checked in. 1 remaining.').exists).ok()
  .expect(Selector('section[aria-label="Admission result"]').innerText).contains('1 × Truffle Popcorn')
  .click(button('Preview ticket'))
  .expect(Selector('[role="status"]').withExactText('Ticket partially checked in').exists).ok()
  .typeText('#staff-count','1').click(button('Confirm admission'))
  .expect(Selector('[role="status"]').withExactText('1 checked in. 0 remaining.').exists).ok()
  .takeScreenshot('g7-live-check-in.png')
  .click(button('Sign out'));

});
test('FAILED retries a new Attempt on the same hold; UNKNOWN protects and later recovers',async t=>{
 const {id,hold}=await checkout(t,1);await fixtureCall('/fixture/next',{status:'FAILED'});
 await t.click(purchase).click(button('Check payment status')).expect(purchase.innerText).match(/retry payment/i);
 const failed=await Selector('[data-testid="attempt-id"]').innerText;
 await fixtureCall('/fixture/next',{status:'UNKNOWN'});await t.click(purchase).click(button('Check payment status'));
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
 await t.click(purchase).expect(Selector('[role="alert"]').exists).ok();
 const before=await fixtureCall('/fixture/stats');const order=before.orders.find(o=>o.bookingId===id);
 await reload();await t.expect(Selector('[data-testid="attempt-id"]').innerText).eql(order.attemptId);
 const after=await fixtureCall('/fixture/stats');await t.expect(after.orders.filter(o=>o.bookingId===id).length).eql(1).expect(after.creates).eql(before.creates);
});

test('Staff cash sale prints the same paid Ticket and separately admits the whole group', async t => {
 const print = ClientFunction(() => { window.print = () => { window.counterPrints = (window.counterPrints || 0) + 1; }; });
 const printCount = ClientFunction(() => window.counterPrints || 0);
 const printable = Selector('article[aria-label="Counter Ticket"]');
 await t.navigateTo(base + '/login?returnTo=%2Fstaff%2Fcreate-booking')
  .typeText(Selector('input[type="email"]'), process.env.G7_STAFF_EMAIL)
  .typeText(Selector('input[type="password"]'), 'G5BrowserTests2026!')
  .click(Selector('button[type="submit"]'))
  .expect(Selector('h1').innerText).eql('Create counter Booking')
  .click('#counter-showtime').click(Selector('#counter-showtime option').withAttribute('value', ids[3]))
  .click(button('E1')).click(button('E2'))
  .typeText('#counter-buyer', 'Counter Fixture')
  .typeText('#counter-contact', 'counter-fixture@example.test')
  .click(button('Hold selected seats'))
  .expect(Selector('h1').innerText).eql('Counter Booking')
  .expect(Selector('article[aria-label="Counter Ticket"]').exists).notOk()
  .click(Selector('input[type="checkbox"]')).click(button('Confirm cash payment'))
  .expect(printable.innerText).contains('Counter Fixture')
  .expect(printable.find('svg title').withText('Counter Ticket QR').exists).ok()
  .expect(Selector('main').innerText).contains('0 of 2 checked in');
 const originalTicket = await printable.innerText;
 const originalQr = await printable.find("svg path").nth(-1).getAttribute("d");
 await print();
 await t.click(button('Print ticket')).expect(printCount()).eql(1)
  .expect(button('Print ticket').hasAttribute('disabled')).notOk()
  .click(button('Print ticket')).expect(printCount()).eql(2)
  .expect(printable.innerText).eql(originalTicket)
  .expect(Selector('main').innerText).contains('0 of 2 checked in');
 await reload();
 await t.expect(printable.innerText).eql(originalTicket)
  .expect(printable.find("svg path").nth(-1).getAttribute("d")).eql(originalQr)
  .click(button('Confirm entire group entry'))
  .expect(Selector('main').innerText).contains('2 of 2 checked in')
  .expect(button('Confirm entire group entry').exists).notOk()
  .takeScreenshot('g8-counter-ticket.png')
  .resizeWindow(375, 812)
  .expect(ClientFunction(() => document.documentElement.scrollWidth <= innerWidth)()).ok()
  .takeScreenshot('g8-counter-ticket-mobile.png');
 const reference=await ClientFunction(()=>new URLSearchParams(location.search).get('booking'))();
 await t.click(Selector('a').withExactText('Back to sales'))
  .typeText(Selector('input[title="Enter the 36-character Booking reference."]'),reference)
  .click(button('Look up Booking'))
  .expect(Selector('[role="status"]').withText('Verified collection recorded').innerText).contains('Ticket issued');
});

test('Admin records a manual refund only after approving the Customer request',async t=>{
 const {id}=await checkout(t,3,"E3","E4");
 await t.click(purchase);
 const attempt=await Selector('[data-testid="attempt-id"]').innerText;
 await fixtureCall('/orders/'+attempt+'/outcome',{status:'SUCCESS'});
 await t.click(button('Check payment status')).click(Selector('a').withText('View Ticket and QR'));
 const target=Selector('.account-ticket').withText(id);
 await t.click(target.find('button').withExactText('Request a refund'))
  .click(Selector('dialog label').withText('E3')).click(Selector('dialog label').withText('E4'))
  .typeText('#refund-reason','Browser refund fixture').click(button('Submit request'))
  .expect(Selector('[role="status"]').withText('submitted for review').exists).ok()
  .expect(target.getAttribute('data-status')).eql('AWAITING_REFUND')
  .click(button('Sign out'))
  .navigateTo(base+'/login?returnTo=%2Fadmin%2Frefunds')
  .typeText(Selector('input[type="email"]'),process.env.G9_ADMIN_EMAIL)
  .typeText(Selector('input[type="password"]'),'G5BrowserTests2026!')
  .click(Selector('button[type="submit"]'));
 const review=Selector('article[aria-label="Customer refund request"]').withText(id);
 await t.expect(review.innerText).contains('Pending review')
  .typeText(review.find('textarea'),'Approved for browser fixture')
  .click(review.find('button').withExactText('Approve request'))
  .expect(review.innerText).contains('Approved')
  .click(review.find('button').withExactText('Record manual refund'))
  .typeText(review.find('input[name="reference"]'), 'MANUAL-' + id);
 await ClientFunction(() => {
  const vietnam = new Date(Date.now()+7*60*60*1000).toISOString().slice(0,19);
  document.querySelector('input[name="occurredAt"]').value=vietnam;
 })();
 await t.click(review.find('button').withExactText('Confirm manual refund'))
  .expect(review.innerText).contains('Refund completed')
  .takeScreenshot('g9-admin-refund.png');
});
