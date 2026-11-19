import { ClientFunction, Selector } from 'testcafe';

const base = process.env.FRONTEND_URL;
fixture('G1 settings with real Spring backend and isolated PostgreSQL').page(base);

test('Admin signs in, publishes a version, refreshes and reads the same selection policy', async t => {
  await t.navigateTo(base + '/login?returnTo=%2Fadmin%2Fsettings');
  await t.typeText(Selector('input[type="email"]'), 'g1-browser-admin@example.test')
    .typeText(Selector('input[type="password"]'), 'G1BrowserTests2026!')
    .click(Selector('button[type="submit"]'))
    .expect(Selector('#settings-refundMinutes').exists).ok();
  const original = Number(await Selector('#settings-maxSeats').value);
  const next = original === 12 ? 13 : 12;
  await t.selectText(Selector('#settings-maxSeats')).typeText(Selector('#settings-maxSeats'), String(next), { replace: true })
    .selectText(Selector('#settings-holdMinutes')).typeText(Selector('#settings-holdMinutes'), '5', { replace: true })
    .click(Selector('button').withExactText('Save settings'))
    .expect(Selector('[role="status"]').withText('Settings saved as version').exists).ok();
  await ClientFunction(() => window.location.reload())();
  await t.expect(Selector('#settings-maxSeats').value).eql(String(next))
    .expect(Selector('#settings-holdMinutes').value).eql('5');
  const observed = await ClientFunction(() => fetch('/api/v1/booking/settings', { cache: 'no-store' })
    .then(response => response.json().then(policy => ({ policy, requestId: response.headers.get('X-Request-ID') }))))();
  await t.expect(observed.policy.maxSeats).eql(next).expect(observed.requestId).match(/^[0-9a-f-]{36}$/)
    .takeScreenshot('admin-settings-real-backend.png');
});
