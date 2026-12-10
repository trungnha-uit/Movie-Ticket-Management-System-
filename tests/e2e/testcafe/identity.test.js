import { ClientFunction, Selector } from 'testcafe';

const base = 'http://127.0.0.1:15173';
const location = ClientFunction(() => window.location.href);
const sessionUser = ClientFunction(() => fetch('/api/v1/identity/me', { credentials: 'include' })
  .then(response => response.json().then(body => ({ status: response.status, body }))));
const googleButton = Selector('.auth-providers button').withText('Google');
const submit = Selector('button[type="submit"]');
const error = Selector('.auth-error');
const uniqueEmail = () => `browser-${Date.now()}-${Math.floor(Math.random() * 100000)}@example.test`;
// ClientFunction must return a browser Promise directly; async transpilation
// introduces module-scoped helpers that cannot be serialized into the browser.
const provisionedMutations = ClientFunction(function (accountEmail) {
  return fetch('/api/v1/identity/csrf').then(function (response) { return response.json(); }).then(function (csrf) {
    function call(path, body, key) {
      var headers = {'Content-Type':'application/json','X-CSRF-TOKEN':csrf.token};
      if (key) headers['Idempotency-Key'] = key;
      return fetch('/api/v1/identity/' + path, {method:'POST',headers:headers,body:JSON.stringify(body)});
    }
    return call('password-reset', {email:accountEmail}).then(function (recovery) {
      return call('email-change', {newEmail:'forbidden@example.test'}, crypto.randomUUID()).then(function (change) {
        return call('profile', {fullName:'Forbidden',phone:''}).then(function (profile) {
          return call('logout', {}).then(function () {
            return {profile:profile.status,change:change.status,recovery:recovery.status};
          });
        });
      });
    });
  });
});

fixture('Identity backend and Google login').page(`${base}/login`);

const pasteVerificationCode = ClientFunction(code => {
  const clipboardData = new DataTransfer();
  clipboardData.setData('text/plain', code);
  document.activeElement.dispatchEvent(new ClipboardEvent('paste', { clipboardData, bubbles: true, cancelable: true }));
});

async function register(t, email, paste = false) {
  await t.navigateTo(`${base}/register`)
    .typeText('#full-name', 'Browser Customer').typeText('#auth-email', email)
    .typeText('#auth-password', 'Password123').typeText('#confirm-password', 'Password123')
    .click(Selector('input[type="checkbox"]')).click(submit)
    .expect(Selector('#verification-digit-1').exists).ok();
  const response = await t.request(`http://127.0.0.1:19090/mail?email=${encodeURIComponent(email)}`);
  const code = response.body.code;
  await t.expect(code).match(/^[0-9]{6}$/);
  if (paste) {
    await t.click('#verification-digit-1');
    await pasteVerificationCode(code);
    await t.expect(Selector('#verification-digit-6').value).eql(code[5])
      .pressKey('tab').pressKey('enter');
  } else {
    for (let i = 0; i < 6; i++) await t.typeText(`#verification-digit-${i + 1}`, code[i], { replace: true });
    await t.click(Selector('button').withText('VERIFY EMAIL'));
  }
  await t.expect(Selector('.auth-completed').exists).ok();
}

async function approveGoogle(t, email, verified = true) {
  await t.expect(Selector('#fixture-email').exists).ok()
    .typeText('#fixture-email', email, { replace: true });
  if (!verified) await t.click('#fixture-verified');
  await t.click('#fixture-approve');
}

test('Email registration verifies code, logs in, survives reload and logs out', async t => {
  const email = uniqueEmail();
  await register(t, email, true);
  await t.navigateTo(`${base}/login`).typeText('#auth-email', email).typeText('#auth-password', 'Password123')
    .click(submit).expect(location()).eql(`${base}/`);
  const first = await sessionUser();
  await t.expect(first.status).eql(200).expect(first.body.user.role).eql('CUSTOMER');
  await t.navigateTo(`${base}/movie-list`);
  const next = await sessionUser();
  await t.expect(next.body.user.id).eql(first.body.user.id);
  await t.navigateTo(`${base}/`);
  await t.click(Selector('a[aria-label="Account: Browser Customer"]'))
    .expect(Selector('#profile-email').value).eql(email)
    .click(Selector('button').withText('Sign out'))
    .expect(Selector('a[aria-label="Sign in to your account"]').exists).ok();
  await t.expect((await sessionUser()).status).eql(401);
});

test('Invalid credentials display an error without creating a session', async t => {
  await t.typeText('#auth-email', uniqueEmail()).typeText('#auth-password', 'WrongPassword123').click(submit)
    .expect(error.innerText).contains('email or password is incorrect');
  await t.expect((await sessionUser()).status).eql(401);
});

test('Verified Google creates an active Customer without email code', async t => {
  const email = uniqueEmail();
  await t.click(googleButton);
  await approveGoogle(t, email);
  await t.expect(location()).eql(`${base}/`);
  const user = await sessionUser();
  await t.expect(user.status).eql(200).expect(user.body.user.email).eql(email).expect(user.body.user.role).eql('CUSTOMER');
  const inbox = await t.request(`http://127.0.0.1:19090/mail?email=${encodeURIComponent(email)}`);
  await t.expect(inbox.body.code).eql(null);
});

test('Google registration creates a Customer and later Google sign-in restores the same account', async t => {
  const email = uniqueEmail();
  await t.navigateTo(`${base}/register`).click(googleButton)
    .expect(error.innerText).contains('Please agree');
  await t.click(Selector('input[type="checkbox"]')).click(googleButton);
  await approveGoogle(t, email);
  await t.expect(location()).eql(`${base}/`);
  const first = await sessionUser();
  await t.expect(first.status).eql(200).expect(first.body.user.role).eql('CUSTOMER');
  await t.click(Selector('a[aria-label="Account: Google Customer"]'))
    .click(Selector('button').withText('Sign out'));
  await t.navigateTo(`${base}/login`).click(googleButton);
  await approveGoogle(t, email);
  await t.expect(location()).eql(`${base}/`);
  await t.expect((await sessionUser()).body.user.id).eql(first.body.user.id);
});

test('Reset email link opens password form with token, changes password and cannot be reused', async t => {
  const email = uniqueEmail();
  await register(t, email);
  await t.navigateTo(`${base}/forgot-password`).typeText('#auth-email', email).click(submit)
    .expect(Selector('.auth-completed').exists).ok();
  const inbox = await t.request(`http://127.0.0.1:19090/mail?email=${encodeURIComponent(email)}`);
  const link = inbox.body.resetLink;
  await t.expect(link).match(/^http:\/\/127\.0\.0\.1:15173\/reset-password#token=[A-Za-z0-9_-]+$/);
  await t.navigateTo(link).expect(Selector('#auth-email').exists).notOk()
    .typeText('#auth-password', 'ChangedPassword123').typeText('#confirm-password', 'Mismatch123').click(submit)
    .expect(error.innerText).contains('passwords do not match')
    .typeText('#confirm-password', 'ChangedPassword123', { replace: true }).click(submit)
    .expect(Selector('.auth-completed').innerText).contains('Your password has been changed')
    .expect(location()).eql(`${base}/reset-password`);
  await t.navigateTo(link).typeText('#auth-password', 'AnotherPassword123')
    .typeText('#confirm-password', 'AnotherPassword123').click(submit)
    .expect(error.innerText).contains('invalid or has expired');
  await t.navigateTo(`${base}/login`).typeText('#auth-email', email)
    .typeText('#auth-password', 'Password123').click(submit)
    .expect(error.innerText).contains('email or password is incorrect')
    .typeText('#auth-password', 'ChangedPassword123', { replace: true }).click(submit)
    .expect(location()).eql(`${base}/`);
});

test('Google Customer creates a password through reset email and keeps both sign-in methods', async t => {
  const email = uniqueEmail();
  await t.navigateTo(`${base}/register`).click(Selector('input[type="checkbox"]')).click(googleButton);
  await approveGoogle(t, email);
  await t.expect(location()).eql(`${base}/`);
  const original = await sessionUser();
  await t.expect(original.status).eql(200);
  await t.click(Selector('a[aria-label="Account: Google Customer"]'))
    .click(Selector('button').withText('Sign out'));
  await t.navigateTo(`${base}/forgot-password`).typeText('#auth-email', email).click(submit)
    .expect(Selector('.auth-completed').exists).ok();
  const inbox = await t.request(`http://127.0.0.1:19090/mail?email=${encodeURIComponent(email)}`);
  await t.expect(inbox.body.resetLink).match(/^http:\/\/127\.0\.0\.1:15173\/reset-password#token=[A-Za-z0-9_-]+$/);
  await t.navigateTo(inbox.body.resetLink).typeText('#auth-password', 'FirstPassword123')
    .typeText('#confirm-password', 'FirstPassword123').click(submit)
    .expect(Selector('.auth-completed').innerText).contains('Your password has been changed')
    .click(Selector('a').withText('BACK TO SIGN IN'))
    .typeText('#auth-email', email).typeText('#auth-password', 'FirstPassword123').click(submit)
    .expect(location()).eql(`${base}/`);
  await t.expect((await sessionUser()).body.user.id).eql(original.body.user.id);
  await t.click(Selector('a[aria-label="Account: Google Customer"]'))
    .click(Selector('button').withText('Sign out'));
  await t.navigateTo(`${base}/login`).click(googleButton);
  await approveGoogle(t, email);
  await t.expect(location()).eql(`${base}/`);
  await t.expect((await sessionUser()).body.user.id).eql(original.body.user.id);
});

test('Missing or invalid reset token offers a new reset link', async t => {
  await t.navigateTo(`${base}/reset-password`)
    .expect(error.innerText).contains('missing its token').expect(submit.hasAttribute('disabled')).ok();
  await t.navigateTo(`${base}/reset-password#token=invalid-token`)
    .typeText('#auth-password', 'Password123').typeText('#confirm-password', 'Password123').click(submit)
    .expect(error.innerText).contains('invalid or has expired')
    .click(Selector('a').withText('Request a new reset link'))
    .expect(location()).eql(`${base}/forgot-password`);
});

test('Unverified Google email is rejected and the error is visible', async t => {
  await t.click(googleButton);
  await approveGoogle(t, uniqueEmail(), false);
  await t.expect(error.innerText).contains('Google has not verified your email')
    .expect((await sessionUser()).status).eql(401);
});

test('Email collision requires password sign-in and explicit Google link', async t => {
  const email = uniqueEmail();
  await register(t, email);
  await t.navigateTo(`${base}/login`).click(googleButton);
  await approveGoogle(t, email);
  await t.expect(error.innerText).contains('Sign in with your password to link Google')
    .expect(submit.innerText).contains('SIGN IN AND LINK GOOGLE')
    .typeText('#auth-email', email).typeText('#auth-password', 'Password123').click(submit);
  await approveGoogle(t, email);
  await t.expect(location()).eql(`${base}/`).expect((await sessionUser()).status).eql(200);
});


test('Profile links Google then verifies a new email while keeping Customer identity', async t => {
  const email = uniqueEmail(), target = uniqueEmail();
  await register(t, email);
  await t.navigateTo(`${base}/login`).typeText('#auth-email', email).typeText('#auth-password', 'Password123').click(submit)
    .expect(location()).eql(`${base}/`);
  const before = await sessionUser();
  await t.navigateTo(`${base}/account`).click(Selector('button').withText('Link Google'));
  await approveGoogle(t, email);
  await t.expect(location()).eql(`${base}/account?googleLink=success`)
    .expect(Selector('[role="status"]').withText('Google linked successfully').exists).ok()
    .typeText('#new-email', target).click(Selector('button').withText('Send email change code'))
    .expect(Selector('[role="status"]').withText('current email remains active').exists).ok()
    .expect(Selector('#profile-email').value).eql(email);
  const inbox = await t.request(`http://127.0.0.1:19090/mail?email=${encodeURIComponent(target)}`);
  await t.expect(inbox.body.code).match(/^[0-9]{6}$/);
  for (let i = 0; i < 6; i++) await t.typeText(`#verification-digit-${i + 1}`, inbox.body.code[i], { replace: true });
  await t.click(Selector('button').withText('Verify new email'))
    .expect(Selector('[role="status"]').withText('verified email has been changed').exists).ok()
    .expect(Selector('#profile-email').value).eql(target);
  const changed = await sessionUser();
  await t.expect(changed.body.user.id).eql(before.body.user.id).expect(changed.body.user.email).eql(target)
    .click(Selector('button').withText('Sign out'));
  await t.navigateTo(`${base}/login`).click(googleButton);
  await approveGoogle(t, email);
  await t.expect(location()).eql(`${base}/`);
  const restored = await sessionUser();
  await t.expect(restored.body.user.id).eql(before.body.user.id).expect(restored.body.user.email).eql(target);
});


test('Profile recovers Google email mismatch, cancellation and invalid state', async t => {
  const email = uniqueEmail();
  await register(t, email);
  await t.navigateTo(`${base}/login`).typeText('#auth-email', email).typeText('#auth-password', 'Password123').click(submit)
    .expect(location()).eql(`${base}/`);
  const before = await sessionUser();
  await t.navigateTo(`${base}/account`).click(Selector('button').withText('Link Google'));
  await approveGoogle(t, uniqueEmail());
  await t.expect(location()).eql(`${base}/account?googleLinkError=GOOGLE_EMAIL_MISMATCH`)
    .expect(Selector('[role="alert"]').withText('current verified email').exists).ok()
    .click(Selector('button').withText('Link Google'))
    .click('#fixture-cancel')
    .expect(Selector('[role="alert"]').withText('cancelled, expired').exists).ok()
    .click(Selector('button').withText('Link Google'));
  await t.expect(Selector('#fixture-email').exists).ok();
  await t.navigateTo(`${base}/login/oauth2/code/google?code=invalid&state=expired`)
    .expect(Selector('[role="alert"]').withText('cancelled, expired').exists).ok();
  await t.expect((await sessionUser()).body.user.id).eql(before.body.user.id);
});

for (const [role, email] of [['ADMIN','g2-admin@example.test'], ['CINEMA_STAFF','g2-staff@example.test']]) {
  test(`${role} password workspace works while profile, email change, recovery and Google remain denied`, async t => {
    await t.typeText('#auth-email', email).typeText('#auth-password', 'G2BrowserTests2026!').click(submit);
    await t.expect(location()).eql(role === 'ADMIN' ? `${base}/admin` : `${base}/staff`);
    await t.expect((await sessionUser()).body.user.role).eql(role);
    await t.navigateTo(`${base}/account`)
      .expect(Selector('#profile-name').exists).notOk()
      .expect(Selector('section[aria-label="Change email"]').exists).notOk()
      .expect(Selector('button').withText('Link Google').exists).notOk();
    const denied = await provisionedMutations(email);
    await t.expect(denied).eql({profile:403,change:403,recovery:200}).navigateTo(`${base}/login`).click(googleButton);
    await approveGoogle(t, email);
    await t.expect(error.innerText).contains('cannot sign in using Google')
      .expect(submit.innerText).notContains('LINK GOOGLE')
      .expect((await sessionUser()).status).eql(401);
    const inbox = await t.request(`http://127.0.0.1:19090/mail?email=${encodeURIComponent(email)}`);
    await t.expect(inbox.body.code).eql(null).expect(inbox.body.resetLink).eql(null);
  });
}
