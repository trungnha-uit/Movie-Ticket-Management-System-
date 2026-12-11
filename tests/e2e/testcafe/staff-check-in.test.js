import { ClientFunction, RequestLogger, RequestMock, Selector } from 'testcafe';
import { publicCatalogFixture } from './public-catalog-fixture';
import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { QRCodeSVG } from 'qrcode.react';
import { mkdir, writeFile } from 'node:fs/promises';
import { join } from 'node:path';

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
const previews = RequestLogger(api('staff/check-ins/preview'), { logRequestBody: true });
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

fixture('Staff check-in interface').page(base).requestHooks(publicCatalogFixture);

test.requestHooks(staff, previews, calls)('A QR image previews the ticket without confirming admission', async t => {
  admitted = 0;
  previews.clear();
  calls.clear();
  const code = 'staff-demo-image-code';
  const svg = renderToStaticMarkup(createElement(QRCodeSVG, { value: code, size: 200, marginSize: 4 }));
  await t.navigateTo(base + '/staff/checkin?showtime=' + showtime.id)
    .expect(Selector('#staff-qr-image').exists).ok();
  const png = await ClientFunction(source => {
    const vector = new DOMParser().parseFromString(source, 'image/svg+xml');
    const width = Number(vector.documentElement.getAttribute('viewBox').split(' ')[2]);
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = width * 8;
    const context = canvas.getContext('2d');
    context.scale(8, 8);
    Array.from(vector.querySelectorAll('path')).forEach(path => {
      context.fillStyle = path.getAttribute('fill');
      context.fill(new Path2D(path.getAttribute('d')));
    });
    return canvas.toDataURL('image/png').split(',')[1];
  })(svg);
  const folder = join(process.cwd(), 'artifacts', 'page-recovery-e2e');
  await mkdir(folder, { recursive: true });
  const path = join(folder, 'staff-demo-ticket.png');
  await writeFile(path, Buffer.from(png, 'base64'));
  await t.setFilesToUpload('#staff-qr-image', path).expect(Selector('#staff-qr').value).eql(code)
    .expect(Selector('[role=status]').withExactText('Ticket valid').exists).ok()
    .expect(previews.contains(entry => JSON.parse(entry.request.body).qrToken === code)).ok()
    .expect(calls.count(() => true)).eql(0);
});

test.requestHooks(staff, RequestMock().onRequestTo(api('identity/password-change')).respond((request, response) => {
  const { currentPassword, newPassword } = JSON.parse(request.body.toString());
  if (currentPassword === 'Previous123' && newPassword === 'Replacement123' && request.headers['x-csrf-token'] === 'staff-test-token') {
    response.setBody(JSON.stringify({ status: 'PASSWORD_CHANGED' }));
  } else {
    response.statusCode = 400;
    response.setBody(JSON.stringify({ code: 'INCORRECT_CURRENT_PASSWORD', message: 'The current password is incorrect.' }));
  }
}, 200, headers))('Staff changes their password from the mobile dashboard with the current password', async t => {
  const dialog = Selector('dialog');
  const submit = dialog.find('button').withExactText('Change password');
  const current = dialog.find('input[name="currentPassword"]');
  const confirmation = dialog.find('input[name="confirmation"]');
  await t.resizeWindow(375, 812).navigateTo(base + '/staff')
    .click(Selector('button[aria-label="Open staff navigation"]'))
    .click(button('Change password'))
    .expect(dialog.visible).ok()
    .expect(current.hasAttribute('required')).ok()
    .typeText(current, 'Wrong123')
    .typeText(dialog.find('input[name="newPassword"]'), 'Replacement123')
    .typeText(confirmation, 'Mismatching123')
    .click(submit)
    .expect(dialog.find('[role="alert"]').innerText).contains('do not match')
    .typeText(confirmation, 'Replacement123', { replace: true })
    .click(submit)
    .expect(dialog.find('[role="alert"]').innerText).contains('current password is incorrect')
    .typeText(current, 'Previous123', { replace: true })
    .click(submit)
    .expect(dialog.find('[role="status"]').innerText).contains('Your password was changed')
    .expect(dialog.find('input[type="password"]').exists).notOk()
    .click(dialog.find('button').withExactText('Done'))
    .expect(dialog.exists).notOk()
    .expect(visit()).eql({ path: '/staff', search: '' });
});

test.requestHooks(staff, RequestMock()
  .onRequestTo(/\/api\/v1\/staff\/bookings\?page=0$/).respond({ items: [], hasMore: false }, 200, headers)
  .onRequestTo(api('identity/logout')).respond({ status: 'SIGNED_OUT' }, 200, headers))
  ('Staff workspace keeps its routes and sign out accessible across screen sizes', async t => {
    const sidebar = Selector('aside[aria-label="Staff navigation"]');
    const nav = sidebar.find('nav');
    const active = nav.find('a[aria-current="page"]');
    const header = Selector('header');
    const open = header.find('button[aria-label="Open staff navigation"]');
    const close = sidebar.find('button[aria-label="Close staff navigation"]');
    const hasFocus = ClientFunction(label => document.activeElement.getAttribute('aria-label') === label);

    await t.resizeWindow(1440, 900).navigateTo(base + '/staff')
      .expect(nav.find('a').count).eql(4)
      .expect(active.innerText).eql('Overview')
      .expect(sidebar.innerText).contains('Test Member')
      .click(nav.find('a').withExactText('Sales'))
      .expect(Selector('main h1').innerText).eql('Counter sales')
      .expect(active.innerText).eql('Sales')
      .expect(header.innerText).contains('Sales')
      .takeScreenshot('staff-workspace-desktop.png')
      .resizeWindow(375, 812)
      .expect(sidebar.visible).notOk()
      .click(open)
      .expect(open.getAttribute('aria-expanded')).eql('true')
      .expect(close.visible).ok()
      .expect(hasFocus('Close staff navigation')).ok()
      .takeScreenshot('staff-workspace-mobile.png')
      .pressKey('esc')
      .expect(sidebar.visible).notOk()
      .expect(hasFocus('Open staff navigation')).ok()
      .click(open).click(nav.find('a').withExactText('Create Booking'))
      .expect(Selector('main h1').innerText).eql('Create counter Booking')
      .expect(header.innerText).contains('Create Booking')
      .expect(sidebar.visible).notOk()
      .click(open).click(nav.find('a').withExactText('Check-in'))
      .expect(Selector('main h1').innerText).eql('Ticket check-in')
      .expect(visit()).eql({ path: '/staff/checkin', search: '' })
      .resizeWindow(640, 375)
      .click(open)
      .expect(active.innerText).eql('Check-in')
      .click(sidebar.find('button[aria-label="Sign out"]'))
      .expect(visit()).eql({ path: '/login', search: '?returnTo=%2Fstaff%2Fcheckin' });
  });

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
