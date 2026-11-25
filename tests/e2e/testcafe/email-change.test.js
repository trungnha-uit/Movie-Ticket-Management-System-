import { ClientFunction, RequestLogger, RequestMock, Selector } from 'testcafe';

const base = process.env.FRONTEND_URL || 'http://127.0.0.1:5173';
const headers = { 'content-type': 'application/json' };
const user = { id: 'customer-email-test', email: 'old@example.test', fullName: 'Email Customer', role: 'CUSTOMER', phone: null };
let failRequest, confirmed, resendCalls, confirmCalls;
const challenge = id => ({ challengeId: id, targetEmail: 'new@example.test', expiresAt: '2026-11-25T10:10:00Z', resendAvailableAt: '2026-11-25T10:01:00Z', remainingAttempts: 5 });
const mock = RequestMock()
  .onRequestTo(/\/api\/v1\/identity\/me$/).respond({ status: 'AUTHENTICATED', user }, 200, headers)
  .onRequestTo({ url: /\/api\/v1\/identity\/profile$/, method: 'get' }).respond((_req, res) => {
    res.setBody(JSON.stringify({ ...user, email: confirmed ? 'new@example.test' : user.email }));
  }, 200, headers)
  .onRequestTo(/\/api\/v1\/identity\/csrf$/).respond({ token: 'email-test-csrf' }, 200, headers)
  .onRequestTo(/\/api\/v1\/tickets\/mine$/).respond({ serverTime: '2026-11-25T10:00:00Z', tickets: [] }, 200, headers)
  .onRequestTo({ url: /\/api\/v1\/identity\/email-change$/, method: 'post' }).respond((_req, res) => {
    res.statusCode = failRequest ? 503 : 201;
    res.setBody(JSON.stringify(failRequest ? { code: 'EMAIL_UNAVAILABLE', message: 'Email delivery is unavailable.' } : challenge('first')));
  }, 201, headers)
  .onRequestTo(/\/api\/v1\/identity\/email-change\/resend$/).respond((_req, res) => {
    resendCalls++;
    res.statusCode = resendCalls === 1 ? 429 : resendCalls === 2 ? 503 : 200;
    res.setBody(JSON.stringify(resendCalls === 1 ? { code: 'RESEND_TOO_EARLY', message: 'Wait sixty seconds before requesting another code.' }
      : resendCalls === 2 ? { code: 'EMAIL_UNAVAILABLE', message: 'Email delivery is unavailable.' } : challenge('replacement')));
  }, 200, headers)
  .onRequestTo(/\/api\/v1\/identity\/email-change\/confirm$/).respond((req, res) => {
    const { code } = JSON.parse(req.body.toString());
    if (code === '000000' || code === '111111') {
      res.statusCode = 400;
      res.setBody(JSON.stringify({ code: 'INVALID_VERIFICATION_CODE', message: code === '000000' ? 'The verification code is incorrect.' : 'The verification code has expired.' }));
    } else if (++confirmCalls === 1) {
      res.statusCode = 503;
      res.setBody(JSON.stringify({ code: 'UNAVAILABLE', message: 'Please retry the same confirmation.' }));
    } else {
      confirmed = true;
      res.setBody(JSON.stringify({ customerId: user.id, email: 'new@example.test', changedAt: '2026-11-25T10:02:00Z' }));
    }
  }, 200, headers);
const requests = RequestLogger(/\/api\/v1\/identity\/email-change/, { logRequestHeaders: true, logRequestBody: true });
const section = Selector('section[aria-label="Change email"]');
const button = label => section.find('button').withText(label);
async function code(t, value) {
  for (let i = 0; i < 6; i++) await t.typeText(`#verification-digit-${i + 1}`, value[i], { replace: true });
}

fixture('Email change UI failure recovery').page(`${base}/account`).requestHooks(mock, requests)
  .beforeEach(() => { failRequest = false; confirmed = false; resendCalls = 0; confirmCalls = 0; requests.clear(); });

test('Failed dispatch keeps the old email and offers a retry without claiming sent success', async t => {
  failRequest = true;
  await t.typeText('#new-email', 'new@example.test').click(button('Send email change code'))
    .expect(section.find('[role="alert"]').innerText).contains('unavailable')
    .expect(section.find('[role="status"]').exists).notOk()
    .expect(Selector('#profile-email').value).eql(user.email)
    .expect(Selector('#new-email').value).eql('new@example.test');
  failRequest = false;
  await t.click(button('Send email change code')).expect(Selector('#verification-digit-1').exists).ok();
  const writes = requests.requests.filter(r => r.request.url.endsWith('/email-change'));
  await t.expect(writes.length).eql(2)
    .expect(writes[0].request.headers['idempotency-key']).eql(writes[1].request.headers['idempotency-key']);
});

test('Wrong, expired and resend errors preserve identity; confirmation retry keeps its operation key', async t => {
  await t.typeText('#new-email', 'new@example.test').click(button('Send email change code'));
  await code(t, '000000');
  await t.click(button('Verify new email')).expect(section.find('[role="alert"]').innerText).contains('incorrect');
  await code(t, '111111');
  await t.click(button('Verify new email')).expect(section.find('[role="alert"]').innerText).contains('expired')
    .expect(Selector('#profile-email').value).eql(user.email)
    .click(button('Resend email change code')).expect(section.find('[role="alert"]').innerText).contains('sixty seconds')
    .click(button('Resend email change code')).expect(section.find('[role="alert"]').innerText).contains('unavailable')
    .expect(Selector('#profile-email').value).eql(user.email)
    .click(button('Resend email change code')).expect(section.find('[role="status"]').innerText).contains('was sent');
  await code(t, '222222');
  await t.click(button('Verify new email')).expect(section.find('[role="alert"]').innerText).contains('retry')
    .click(button('Verify new email')).expect(Selector('#profile-email').value).eql('new@example.test')
    .expect(section.find('[role="status"]').innerText).contains('has been changed');
  const confirmations = requests.requests.filter(r => r.request.url.endsWith('/confirm'));
  await t.expect(confirmations.length).eql(4)
    .expect(confirmations[2].request.headers['idempotency-key']).eql(confirmations[3].request.headers['idempotency-key'])
    .expect(confirmations[0].request.headers['idempotency-key']).notEql(confirmations[1].request.headers['idempotency-key'])
    .expect(confirmations.every(r => r.request.headers['x-csrf-token'] === 'email-test-csrf')).ok()
    .expect(ClientFunction(() => location.pathname)()).eql('/account');
});
