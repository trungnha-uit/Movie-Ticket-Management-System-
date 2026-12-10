import { RequestLogger, RequestMock, Selector } from 'testcafe';

const booking = '68c408c8-0fe3-44b3-b026-ffd02e642b51';
const request = 'e81b2fac-9831-4aec-9ab0-d21ff7c4c752';
const headers = { 'content-type': 'application/json' };
const retrievalPath = new RegExp(`/api/v1/admin/bookings/${booking}/archive-retrieval$`);
const retrievals = RequestLogger({ url: retrievalPath, method: 'post' }, { logRequestHeaders: true });
const mock = RequestMock()
    .onRequestTo(/\/api\/v1\/identity\/me$/)
    .respond({ status: 'AUTHENTICATED', user: { id: 'g11-admin', fullName: 'Archive Admin', email: 'archive@example.test', role: 'ADMIN' } }, 200, headers)
    .onRequestTo(/\/api\/v1\/identity\/csrf$/).respond({ token: 'fixture-token' }, 200, headers)
    .onRequestTo(/\/api\/v1\/admin\/(?:users|bookings)\?/).respond({ items: [], total: 0, page: 0, size: 25 }, 200, headers)
    .onRequestTo(/\/api\/v1\/admin\/(?:dashboard|statistics)(?:\?|$)/).respond({}, 200, headers)
    .onRequestTo(new RegExp(`/api/v1/admin/bookings/${booking}/archive-index$`))
    .respond({ bookingId: booking, state: 'VERIFIED' }, 200, headers)
    .onRequestTo({ url: retrievalPath, method: 'post' })
    .respond({ id: request, bookingId: booking, requestedAt: '2026-12-10T02:00:00Z', dueAt: '2026-12-11T02:00:00Z', fulfilledAt: null }, 201, headers);

fixture('Admin archive lookup').page(process.env.FRONTEND_URL).requestHooks(mock, retrievals);

test('Admin looks up an archive across dates and keeps the request identity on refresh', async t => {
    const card = Selector('section[aria-labelledby="archive-search-title"]');
    await t.navigateTo(process.env.FRONTEND_URL + '/admin/bookings')
        .typeText(card.find('input'), booking)
        .click(card.find('button').withText('Find archive'))
        .expect(card.innerText).contains('VERIFIED')
        .click(card.find('button').withText('Request archive details'))
        .expect(card.innerText).contains(request)
        .click(card.find('button').withText('Refresh request'))
        .expect(retrievals.count(() => true)).eql(2);
    const keys = retrievals.requests.map(item => item.request.headers['idempotency-key']);
    await t.expect(keys[0]).ok().expect(keys[1]).eql(keys[0]);
});
