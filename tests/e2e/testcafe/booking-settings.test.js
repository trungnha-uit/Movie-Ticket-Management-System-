import { ClientFunction, RequestMock, Selector } from 'testcafe';

const base = process.env.FRONTEND_URL || 'http://127.0.0.1:5173';
const headers = { 'content-type': 'application/json' };
let maximum = 12;
let unavailable = false;
const api = RequestMock().onRequestTo(/\/api\/v1\/booking\/settings$/).respond((_req, response) => {
  response.statusCode = unavailable ? 503 : 200;
  response.setBody(JSON.stringify(unavailable ? { message: 'Unavailable' } : { version: 2, maxSeats: maximum }));
}, 200, headers).onRequestTo(/\/api\/v1\/identity\/me$/).respond({}, 401, headers);

async function openSelection(t) {
  const date = await ClientFunction(() => {
    const day = new Date();
    return `${day.getFullYear()}-${String(day.getMonth()+1).padStart(2,'0')}-${String(day.getDate()).padStart(2,'0')}`;
  })();
  await t.navigateTo(`${base}/seat-selection?movie=chronicles-of-dust&date=${date}&cinema=0&time=11%3A30`);
}
const seat = Selector('.seat-selection-seat:not(.booked)');
const selected = Selector('.seat-selection-seat.selected');
fixture('G1 server supplied selection limits (mock API)').page(base).requestHooks(api)
  .beforeEach(() => { maximum = 12; unavailable = false; });

test('Above-ten limit permits twelve, then prevents additions and keeps deselection', async t => {
  await openSelection(t);
  await t.expect(Selector('#seat-selection-limit').innerText).contains('Maximum 12');
  for (let i=0; i<12; i++) await t.click(seat.nth(i));
  await t.expect(selected.count).eql(12).expect(seat.nth(12).hasAttribute('disabled')).ok()
    .click(seat.nth(0)).expect(selected.count).eql(11).click(seat.nth(12)).expect(selected.count).eql(12);
});

test('Refocusing refreshes a lowered limit without silently removing chosen seats', async t => {
  await openSelection(t);
  await t.expect(Selector('#seat-selection-limit').innerText).contains('Maximum 12');
  for (let i=0; i<5; i++) await t.click(seat.nth(i));
  maximum = 4;
  await ClientFunction(() => window.dispatchEvent(new Event('focus')))();
  await t.expect(Selector('#seat-selection-limit').innerText).contains('5/4')
    .expect(Selector('.seat-selection-checkout').hasAttribute('disabled')).ok()
    .click(seat.nth(0)).expect(selected.count).eql(4)
    .expect(seat.nth(8).hasAttribute('disabled')).ok();
});

test('Unavailable policy blocks selection and offers retry without a fixed fallback', async t => {
  unavailable = true;
  await openSelection(t);
  await t.expect(Selector('#seat-selection-limit').innerText).contains('could not be loaded')
    .expect(seat.nth(0).hasAttribute('disabled')).ok();
  unavailable = false; maximum = 3;
  await t.click(Selector('#seat-selection-limit button')).expect(Selector('#seat-selection-limit').innerText).contains('Maximum 3')
    .click(seat.nth(0)).expect(selected.count).eql(1);
});
