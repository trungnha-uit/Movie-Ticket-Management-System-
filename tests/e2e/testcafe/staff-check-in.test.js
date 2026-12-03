import { ClientFunction, RequestLogger, RequestMock, Selector } from 'testcafe';

const base = process.env.FRONTEND_URL || 'http://127.0.0.1:5173';
const headers = { 'content-type': 'application/json' };
const account = role => ({ id: 'staff-test', fullName: 'Test Member', email: 'member@example.test', role });
const api = name => new RegExp('/api/v1/' + name + '$');
const identity = role => RequestMock().onRequestTo(api('identity/me'))
  .respond({ status: 'AUTHENTICATED', user: account(role) }, 200, headers);
const showtime = {
  id: 'show-1', movie: 'Chronicles of Dust', hall: 'Hall 1',
  startsAt: '2026-12-03T12:00:00Z', opensAt: '2026-12-03T11:30:00Z', closesAt: '2026-12-03T12:15:00Z',
};
const button = text => Selector('button').withExactText(text);
const visit = ClientFunction(() => ({ path: location.pathname, search: location.search }));
const loseNextConfirmResponse = ClientFunction(() => {
  const original = window.fetch.bind(window);
  let drop = true;
  window.fetch = (...args) => original(...args).then(response => {
    if (drop && String(args[0]).endsWith('/staff/check-ins')) {
      drop = false;
      throw new TypeError('Simulated lost confirmation response');
    }
    return response;
  });
});
const calls = RequestLogger(api('staff/check-ins'), { logRequestHeaders: true, logRequestBody: true });
let admitted = 0;
const results = new Map();
const staff = identity('CINEMA_STAFF')
  .onRequestTo(api('identity/csrf')).respond({ token: 'staff-test-token' }, 200, headers)
  .onRequestTo(api('staff/showtimes')).respond({ cinema: 'Lumiere District 1', showtimes: [showtime], serverTime: showtime.startsAt }, 200, headers)
  .onRequestTo(api('staff/check-ins/preview')).respond((_request, response) => {
    response.setBody(JSON.stringify({
      result: admitted === 5 ? 'FULLY_USED' : admitted ? 'PARTIALLY_USED' : 'VALID',
      rights: { purchasedCount: 5, admittedCount: admitted, refundedCount: 0, blockedCount: 0, remainingAdmissions: 5 - admitted },
    }));
  }, 200, headers)
  .onRequestTo(api('staff/check-ins')).respond((request, response) => {
    const key = request.headers['idempotency-key'];
    if (!results.has(key)) {
      const count = JSON.parse(request.body.toString()).count;
      admitted += count;
      results.set(key, { result: 'ACCEPTED', admittedCount: count, remainingAdmissions: 5 - admitted, processedAt: showtime.startsAt });
    }
    response.setBody(JSON.stringify(results.get(key)));
  }, 200, headers);

fixture('Staff check-in interface').page(base);

test.requestHooks(staff, calls)('Preview, confirm 3+2, and retry a lost response using the original key', async t => {
  admitted = 0;
  results.clear();
  calls.clear();
  await t.resizeWindow(1440, 900).navigateTo(base + '/staff')
    .expect(Selector('h1').innerText).eql('Staff overview')
    .click(Selector('a').withExactText('Check in'))
    .expect(Selector('h1').innerText).eql('Ticket check-in')
    .typeText('#staff-qr', 'test-original-qr').pressKey('enter')
    .expect(Selector('[role="status"]').withExactText('Ticket valid').exists).ok()
    .expect(calls.count(() => true)).eql(0)
    .typeText('#staff-count', '3');
  await loseNextConfirmResponse();
  await t.click(button('Confirm admission'))
    .expect(Selector('[role="alert"]').innerText).contains('Retry this confirmation')
    .expect(button('Change showtime').hasAttribute('disabled')).ok()
    .click(button('Retry confirmation'))
    .expect(Selector('[role="status"]').withExactText('3 checked in. 2 remaining.').exists).ok()
    .expect(calls.count(() => true)).eql(2);
  await t.expect(calls.requests[0].request.headers['idempotency-key']).eql(calls.requests[1].request.headers['idempotency-key']);
  await t.click(button('Preview ticket')).typeText('#staff-count', '2').click(button('Confirm admission'))
    .expect(Selector('[role="status"]').withExactText('2 checked in. 0 remaining.').exists).ok();
  await t.expect(calls.requests[2].request.headers['idempotency-key']).notEql(calls.requests[0].request.headers['idempotency-key'])
    .click(button('Preview ticket'))
    .expect(Selector('[role="status"]').withExactText('All admissions have been used.').exists).ok()
    .expect(button('Confirm admission').exists).notOk()
    .takeScreenshot('staff-check-in-desktop.png')
    .resizeWindow(375, 812)
    .expect(ClientFunction(() => document.documentElement.scrollWidth <= innerWidth)()).ok()
    .takeScreenshot('staff-check-in-mobile.png');
});

for (const role of ['CUSTOMER', 'ADMIN']) {
  test.requestHooks(identity(role))(role + ' cannot open a Staff route', async t => {
    await t.navigateTo(base + '/staff/checkin')
      .expect(Selector('main').innerText).contains('403')
      .expect(Selector('#staff-qr').exists).notOk();
  });
}

test.requestHooks(RequestMock().onRequestTo(api('identity/me')).respond({}, 401, headers))
  ('Anonymous visitors sign in with their selected-showtime return URL', async t => {
    await t.navigateTo(base + '/staff/checkin?showtime=show-1')
      .expect(visit()).eql({ path: '/login', search: '?returnTo=%2Fstaff%2Fcheckin%3Fshowtime%3Dshow-1' });
  });
