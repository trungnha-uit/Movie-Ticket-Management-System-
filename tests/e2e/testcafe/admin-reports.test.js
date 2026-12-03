import { ClientFunction, RequestLogger, RequestMock, Selector } from 'testcafe';

const base = process.env.FRONTEND_URL || 'http://127.0.0.1:5173';
const headers = { 'content-type': 'application/json' };
const admin = { id: 'admin', fullName: 'Admin', email: 'admin@example.test', role: 'ADMIN' };
const session = RequestMock().onRequestTo(/\/api\/v1\/identity\/me$/)
  .respond({ status: 'AUTHENTICATED', user: admin }, 200, headers);
const id = '4ff8a0e9-5ebd-49a2-9707-a80f4cfe4830';
const cutoff = '2026-12-03T02:10:00Z';
const options = { firstOpening: '2026-10-01', openingSource: 'Opening register', today: '2026-12-03',
  cinemas: [{ id, name: 'Central Cinema' }], methods: ['ALL', 'CASH', 'BANK_TRANSFER', 'CARD'] };
const api = RequestMock().onRequestTo(/\/api\/v1\/(locations|genres)$/).respond({ items: [] }, 200, headers)
  .onRequestTo(/\/api\/v1\/movies\?/).respond({ items: [], total: 0, page: 0, size: 4 }, 200, headers)
  .onRequestTo(/\/api\/v1\/admin\/reports\/options/)
  .respond(options, 200, headers)
  .onRequestTo(/\/api\/v1\/admin\/reports\/revenue\?/).respond((req, res) => {
    const filter = new URL(req.url).searchParams;
    res.setBody(JSON.stringify({ id, version: 1, cutoff, report: {
      filters: { from: filter.get('from'), through: filter.get('through'), cinemaId: null, method: filter.get('method') },
      gross: 0, refunds: 50000, net: -50000, paidOrders: 0, average: 0, snapshots: [],
      lines: [{ allocation: { id: 'allocation', effectiveOn: '2026-12-01', cinemaId: id, amountVnd: -50000, originalMonth: '2026-11-01',
        adjustmentReason: 'Source period closed', recordedAt: cutoff }, source: { method: 'BANK_TRANSFER', evidenceId: 'evidence-id', occurredAt: cutoff, verifiedAt: cutoff } }],
    } }));
  }, 200, headers)
  .onRequestTo(/\/api\/v1\/admin\/reports\/views\/[^/]+\/xlsx/).respond('', 200, { 'content-type': 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' })
  .onRequestTo(/\/api\/v1\/admin\/reports\/profit\?/).respond({
    id, version: 1, cutoff, report: { cinemaId: id, month: '2026-11', totals: { A: 50000, B: 0 },
      missing: ['D','E','G1','G2','G3','G4'], history: [], allocations: [], financialSources: {}, snapshots: [] }
  }, 200, headers)
  .onRequestTo(/\/api\/v1\/admin\/reports\/profit\/inputs\?/).respond([], 200, headers)
  .onRequestTo(/\/api\/v1\/admin\/(users|bookings|movies)\?/).respond({ items: [], total: 0, page: 0, size: 25 }, 200, headers)
  .onRequestTo(/\/api\/v1\/admin\/dashboard\?/).respond({ generatedAt: cutoff, from: '2026-12-01', through: '2026-12-03',
    users: 0, activeMovies: 0, current: { bookings: 0, revenue: 0 }, previous: { bookings: 0, revenue: 0 },
    revenue: [], previousRevenue: [], recentBookings: [], topMovies: [], genres: [] }, 200, headers);
const exports = RequestLogger(/\/api\/v1\/admin\/reports\/views\/[^/]+\/xlsx/);
const button = text => Selector('button').withExactText(text);
const hasHorizontalOverflow = ClientFunction(() => document.documentElement.scrollWidth > innerWidth);

fixture('G10 Reports Admin workspace (mock API)').page(base).requestHooks(session, api, exports);

test('Narrow revenue view keeps refund-only amounts, source context and export version', async t => {
  exports.clear();
  await t.resizeWindow(375, 812).navigateTo(base + '/admin/reports');
  const method = Selector('select[name=method]');
  await t.expect(method.find('option').count).eql(4).click(method).click(method.find('option').withText('Bank transfer'));
  await t.click(button('Run report')).expect(Selector('table').innerText).contains('evidence-id')
    .expect(Selector('table').innerText).contains('Source period closed')
    .expect(Selector('dt').withExactText('Net revenue').parent().find('dd').innerText).contains('-50.000')
    .expect(hasHorizontalOverflow()).notOk()
    .click(button('Export Excel'))
    .expect(exports.contains(record => record.request.url.endsWith('/' + id + '/xlsx'))).ok();
});

test('Profit view differentiates explicit zero and missing costs', async t => {
  await t.resizeWindow(1024, 768).navigateTo(base + '/admin/reports').click(button('Profit'));
  const cinemas = Selector('select[name=cinemaId]');
  await t.click(cinemas).click(cinemas.find('option').withText('Central Cinema')).click(button('Run profit report'))
    .expect(Selector('dt').withText('Concessions net revenue').parent().find('dd').innerText).contains('0')
    .expect(Selector('dt').withText('Movie licensing costs').parent().find('dd').innerText).eql('Missing input')
    .expect(button('Close month').hasAttribute('disabled')).ok()
    .expect(Selector('input[name=reference]').exists).ok();
});
