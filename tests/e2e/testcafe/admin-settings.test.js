import { ClientFunction, RequestLogger, RequestMock, Selector } from 'testcafe';

const base = process.env.FRONTEND_URL || 'http://127.0.0.1:5173';
const headers = { 'content-type': 'application/json' };
const endpoint = /\/api\/v1\/admin\/settings$/;
let current;
let unavailable;
const actor = { id: '00000000-0000-0000-0000-000000000001', fullName: 'Admin', email: 'admin@example.test', role: 'ADMIN' };
const session = (role = 'ADMIN') => RequestMock().onRequestTo(/\/api\/v1\/identity\/me$/)
  .respond({ status: 'AUTHENTICATED', user: { ...actor, role } }, 200, headers);
const extras = RequestMock().onRequestTo(/\/api\/v1\/admin\/(users|bookings|movies)\?/)
  .respond({ items: [], total: 0, page: 0, size: 25 }, 200, headers)
  .onRequestTo(/\/api\/v1\/admin\/dashboard\?days=/).respond({
    generatedAt: '2026-11-19T00:00:00Z', from: '2026-10-21', through: '2026-11-19', users: 1, activeMovies: 0,
    current: { bookings: 0, revenue: 0 }, previous: { bookings: 0, revenue: 0 }, revenue: [], previousRevenue: [], recentBookings: [], topMovies: [], genres: [],
  }, 200, headers);
const api = RequestMock().onRequestTo({ url: endpoint, method: 'get' }).respond((_req, response) => {
  response.statusCode = unavailable ? 503 : 200;
  response.setBody(JSON.stringify(unavailable ? { message: 'Settings unavailable. Try again.' } : current));
}, 200, headers).onRequestTo(/\/api\/v1\/identity\/csrf$/).respond({ token: 'settings-csrf' }, 200, headers)
  .onRequestTo({ url: endpoint, method: 'put' }).respond((request, response) => {
    const input = JSON.parse(request.body.toString());
    if (request.headers['x-csrf-token'] !== 'settings-csrf') { response.statusCode = 403; response.setBody('{}'); return; }
    if (input.expectedVersion !== current.version) { response.statusCode = 409; response.setBody(JSON.stringify({ code: 'SETTINGS_CONFLICT' })); return; }
    const { expectedVersion, ...values } = input;
    current = { ...current, ...values, version: expectedVersion + 1, changedBy: actor.id };
    response.setBody(JSON.stringify(current));
  }, 200, headers);
const writes = RequestLogger({ url: endpoint, method: 'put' }, { logRequestHeaders: true, logRequestBody: true });
const save = Selector('button').withExactText('Save settings');
const field = key => Selector(`#settings-${key}`);
async function replace(t, key, value) { await t.selectText(field(key)).typeText(field(key), value, { replace: true }); }
fixture('G1 Admin settings (mock API)').page(base).beforeEach(() => {
  current = { version: 1, maxSeats: 10, holdMinutes: 10, bufferMinutes: 15, refundMinutes: 180, changedAt: '2026-11-19T00:00:00Z', changedBy: null };
  unavailable = false; writes.clear();
});

test.requestHooks(session(), extras, api)('Primary Save settings label stays readable on hover', async t => {
  await t.navigateTo(base + '/admin/settings')
    .expect(save.visible).ok()
    .expect(save.getStyleProperty('color')).eql('rgb(255, 255, 255)')
    .expect(save.getStyleProperty('background-color')).eql('rgb(17, 118, 108)')
    .hover(save)
    .expect(save.getStyleProperty('color')).eql('rgb(255, 255, 255)')
    .expect(save.getStyleProperty('background-color')).match(/^rgb\((17, 118, 108|16, 110, 100)\)$/);
});

test.requestHooks(session(), extras, api, writes)('Direct load shows four settings and saves with CSRF and expected version', async t => {
  await t.navigateTo(base + '/admin/settings').expect(field('refundMinutes').value).eql('180')
    .expect(field('maxSeats').value).eql('10').expect(field('holdMinutes').value).eql('10').expect(field('bufferMinutes').value).eql('15');
  await replace(t, 'maxSeats', '12'); await replace(t, 'holdMinutes', '5'); await replace(t, 'bufferMinutes', '7');
  await t.click(save).expect(Selector('[role="status"]').withText('Settings saved as version 2.').exists).ok()
    .expect(field('maxSeats').value).eql('12').expect(writes.count(() => true)).eql(1)
    .expect(writes.contains(record => record.request.headers['x-csrf-token'] === 'settings-csrf' && JSON.parse(record.request.body).expectedVersion === 1)).ok();
  await ClientFunction(() => window.location.reload())();
  await t.expect(field('maxSeats').value).eql('12');
});

test.requestHooks(session(), extras, api, writes)('Invalid values never submit a partial configuration', async t => {
  await t.navigateTo(base + '/admin/settings').expect(field('maxSeats').value).eql('10');
  for (const value of ['0', '-1', '1.5', '2147483648', '1e2']) {
    await replace(t, 'maxSeats', value);
    await t.click(save).expect(Selector('[role="alert"]').innerText).contains('positive whole number');
  }
  await t.expect(writes.count(() => true)).eql(0);
  await replace(t, 'maxSeats', '2147483647');
  await t.click(save).expect(Selector('[role="status"]').withText('version 2').exists).ok();
});

test.requestHooks(session(), extras, api, writes)('Concurrent change keeps the draft and requires explicit reload', async t => {
  await t.navigateTo(base + '/admin/settings').expect(field('maxSeats').value).eql('10');
  await replace(t, 'maxSeats', '12');
  current = { ...current, version: 2, maxSeats: 4 };
  await t.click(save).expect(Selector('[role="alert"]').innerText).contains('Another administrator')
    .expect(field('maxSeats').value).eql('12').expect(save.hasAttribute('disabled')).ok()
    .click(Selector('button').withExactText('Reload current settings')).expect(field('maxSeats').value).eql('4');
  await replace(t, 'maxSeats', '8');
  await t.click(save).expect(Selector('[role="status"]').withText('version 3').exists).ok();
});

test.requestHooks(session(), extras, api)('Settings navigation preserves the Admin layout and no root alias exists', async t => {
  await t.navigateTo(base + '/admin/users').expect(Selector('h1').innerText).eql('User management');
  await ClientFunction(() => { document.querySelector('aside[aria-label="Admin navigation"]').dataset.g1Marker = 'preserved'; })();
  await t.click(Selector('a[href="/admin/settings"]')).expect(field('maxSeats').value).eql('10')
    .expect(Selector('aside[aria-label="Admin navigation"]').getAttribute('data-g1-marker')).eql('preserved')
    .navigateTo(base + '/setting').expect(Selector('.error-page-code').innerText).eql('404');
});

test.requestHooks(session(), extras, api)('Failed settings read offers retry', async t => {
  unavailable = true;
  await t.navigateTo(base + '/admin/settings').expect(Selector('[role="alert"]').innerText).contains('unavailable');
  unavailable = false;
  await t.click(Selector('button').withExactText('Try again')).expect(field('maxSeats').value).eql('10');
});

for (const role of ['CUSTOMER', 'CINEMA_STAFF']) test.requestHooks(session(role), extras, api, writes)(`${role} cannot open settings`, async t => {
  await t.navigateTo(base + '/admin/settings').expect(Selector('.error-page-code').innerText).eql('403')
    .expect(writes.count(() => true)).eql(0);
});
