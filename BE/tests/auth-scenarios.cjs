const assert = require('node:assert/strict');
const { randomBytes, createHash, createPublicKey, verify } = require('node:crypto');

async function runAuthScenarios({ request, base, sql, google, frontendCallback = google.origin + "/frontend-callback" }) {
  const password = 'Correct-password-123';
  const register = (username, email, extra = {}) => request('auth', 'POST', '/api/auth/register', {
    username, email, fullName: `Khách ${username}`, password, ...extra,
  }, 201, '');
  console.log('Auth: register/login, BCrypt, claims, JWKS, ADMIN/CLIENT');
  const alice = await register('alice', 'alice@example.test', { role: 'ADMIN', status: 'ACTIVE' });
  let bob = await register('bob', 'bob@example.test');
  assert.equal(alice.user.role, 'CLIENT');
  assert.equal(alice.user.emailVerified, false);
  assert.equal(alice.user.passwordHash, undefined);
  assert.equal(alice.user.passwordLoginEnabled, true);
  assert.equal(alice.user.googleLinked, false);
  await request('auth', 'POST', '/api/auth/register', { username: 'ALICE', email: 'different@example.test', fullName: 'Test', password }, 409, '');
  await request('auth', 'POST', '/api/auth/register', { username: 'different', email: 'ALICE@example.test', fullName: 'Test', password }, 409, '');
  await request('auth', 'POST', '/api/auth/register', { username: 'short', email: 'short@example.test', fullName: 'Test', password: 'short' }, 400, '');
  await request('auth', 'POST', '/api/auth/register', { username: 'longutf8', email: 'utf8@example.test', fullName: 'Test', password: 'ậ'.repeat(25) }, 400, '');
  const stored = await sql(`SELECT password_hash FROM users WHERE id = ${alice.user.id}`);
  assert.match(stored, /^\$2[aby]\$12\$/);
  assert.notEqual(stored, password);
  const unknown = await request('auth', 'POST', '/api/auth/login', { username: 'unknown', password }, 401, '');
  const incorrect = await request('auth', 'POST', '/api/auth/login', { username: 'alice', password: 'Wrong-password-123' }, 401, '');
  assert.equal(unknown.detail, incorrect.detail);
  const byEmail = await request('auth', 'POST', '/api/auth/login', { username: 'ALICE@example.test', password }, 200, '');
  assert.equal(byEmail.user.id, alice.user.id);
  await request('auth', 'GET', '/api/auth/me', undefined, 401, '');
  assert.equal((await fetch(base('auth') + '/api/auth/me', { headers: { Accept: 'text/html' }, redirect: 'manual' })).status, 401);
  const me = await request('auth', 'GET', '/api/auth/me', undefined, 200, alice.accessToken);
  assert.equal(me.id, alice.user.id);
  await request('auth', 'GET', '/api/admin/users', undefined, 403, alice.accessToken);
  await request('auth', 'GET', '/api/admin/users');
  const jwks = await request('auth', 'GET', '/.well-known/jwks.json', undefined, 200, '');
  assert.equal(jwks.keys[0].d, undefined);
  const parts = alice.accessToken.split('.');
  assert.ok(verify('RSA-SHA256', Buffer.from(`${parts[0]}.${parts[1]}`), createPublicKey({ key: jwks.keys[0], format: 'jwk' }), Buffer.from(parts[2], 'base64url')));
  const claims = JSON.parse(Buffer.from(parts[1], 'base64url'));
  assert.equal(claims.sub, String(alice.user.id));
  assert.equal(claims.iss, base('auth'));
  assert.ok(claims.aud.includes('booking-service'));
  assert.equal(claims.exp - claims.iat, 900);
  await request('auth', 'GET', '/api/auth/me', undefined, 401, alice.accessToken.slice(0, -4) + 'AAAA');
  for (const [service, path] of [['trips', '/api/buses'], ['employees', '/employees'], ['booking', '/api/v1/orders']]) {
    await request(service, 'GET', path, undefined, 403, alice.accessToken);
  }

  console.log('Auth: refresh rotation/reuse, logout, blocked accounts');
  const rotated = await request('auth', 'POST', '/api/auth/refresh', { refreshToken: alice.refreshToken }, 200, '');
  await request('auth', 'POST', '/api/auth/refresh', { refreshToken: alice.refreshToken }, 401, '');
  await request('auth', 'POST', '/api/auth/refresh', { refreshToken: rotated.refreshToken }, 401, '');
  const session = await request('auth', 'POST', '/api/auth/login', { username: 'alice', password }, 200, '');
  await request('auth', 'POST', '/api/auth/logout', { refreshToken: session.refreshToken }, 204, '');
  await request('auth', 'POST', '/api/auth/refresh', { refreshToken: session.refreshToken }, 401, '');
  await request('auth', 'POST', '/api/auth/logout', { refreshToken: 'unknown-token' }, 204, '');
  const concurrent = await request('auth', 'POST', '/api/auth/login', { username: 'alice', password }, 200, '');
  const statuses = await Promise.all([1, 2].map(() => fetch(base('auth') + '/api/auth/refresh', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ refreshToken: concurrent.refreshToken }),
  }).then(r => r.status)));
  assert.deepEqual(statuses.sort(), [200, 401]);
  const bobStatus = `/api/admin/users/${bob.user.id}/status`;
  const secondBobSession = await request('auth', 'POST', '/api/auth/login', { username: 'bob', password }, 200, '');
  const adminProfile = await request('auth', 'GET', '/api/auth/me');
  await request('auth', 'PATCH', bobStatus, { status: 'BLOCKED' }, 403, alice.accessToken);
  await request('auth', 'PATCH', `/api/admin/users/${adminProfile.id}/status`, { status: 'BLOCKED' }, 403);
  await request('auth', 'PATCH', bobStatus, { status: 'INVALID' }, 400);
  assert.equal((await request('auth', 'PATCH', bobStatus, { status: 'BLOCKED' })).status, 'BLOCKED');
  assert.equal((await request('auth', 'PATCH', bobStatus, { status: 'BLOCKED' })).status, 'BLOCKED');
  await request('auth', 'POST', '/api/auth/login', { username: 'bob', password }, 401, '');
  await request('auth', 'GET', '/api/auth/me', undefined, 401, bob.accessToken);
  await request('auth', 'POST', '/api/auth/refresh', { refreshToken: bob.refreshToken }, 401, '');
  assert.equal((await request('auth', 'PATCH', bobStatus, { status: 'ACTIVE' })).status, 'ACTIVE');
  await request('auth', 'GET', '/api/auth/me', undefined, 401, secondBobSession.accessToken);
  await request('auth', 'POST', '/api/auth/refresh', { refreshToken: secondBobSession.refreshToken }, 401, '');
  bob = await request('auth', 'POST', '/api/auth/login', { username: 'bob', password }, 200, '');

  // Thực hiện đủ redirect qua Spring và OIDC provider giả, giữ cookie riêng mỗi phiên.
  async function oauth(profile, { linkUrl, badState = false } = {}) {
    google.setProfile(profile);
    const verifier = randomBytes(32).toString('base64url');
    const challenge = createHash('sha256').update(verifier).digest('base64url');
    const cookies = new Map();
    let url = linkUrl || `${base('auth')}/api/auth/google/start?codeChallenge=${challenge}`;
    // Link URL đã ràng buộc với verifier của lời gọi startLink, do caller thay verifier ở exchange.
    for (let step = 0; step < 5; step++) {
      const headers = url.startsWith(base('auth')) ? { Cookie: [...cookies].map(([k, v]) => `${k}=${v}`).join('; ') } : {};
      const response = await fetch(url, { redirect: 'manual', headers, signal: AbortSignal.timeout(15000) });
      for (const cookie of response.headers.getSetCookie()) {
        const [key, value] = cookie.split(';')[0].split('='); cookies.set(key, value);
      }
      const location = response.headers.get('location');
      assert.ok(location, `Expected redirect from ${url}, got ${response.status}: ${await response.text()}`);
      url = new URL(location, url).toString();
      if (badState && url.startsWith(base('auth') + '/login/oauth2/code/google')) {
        const changed = new URL(url); changed.searchParams.set('state', 'forged-state'); url = changed.toString();
      }
      if (url.startsWith(frontendCallback)) {
        const result = new URL(url).searchParams;
        assert.equal(result.get('access_token'), null);
        const anonymous = await fetch(base('auth') + '/api/auth/me', { headers: { Cookie: [...cookies].map(([k, v]) => `${k}=${v}`).join('; ') } });
        assert.equal(anonymous.status, 401); // HttpSession OAuth không cấp quyền gọi API.
        return { code: result.get('code'), error: result.get('error'), verifier };
      }
    }
    throw new Error('Too many OAuth redirects');
  }
  const exchange = (result, expected = 200, verifier = result.verifier) => request('auth', 'POST', '/api/auth/google/exchange', { code: result.code, codeVerifier: verifier }, expected, '');
  console.log('Google: OIDC callback, one-time code, PKCE, stable subject');
  const googleProfile = { sub: 'google-new-user', email: 'google-new@example.test', name: 'Google New' };
  const first = await oauth(googleProfile);
  assert.ok(first.code, first.error);
  await exchange(first, 401, randomBytes(32).toString('base64url'));
  const googleUser = await exchange(first);
  assert.equal(googleUser.user.role, 'CLIENT');
  assert.equal(googleUser.user.passwordLoginEnabled, false);
  assert.equal(googleUser.user.googleLinked, true);
  assert.equal(googleUser.user.emailVerified, true);
  assert.equal(await sql(`SELECT password_hash IS NULL FROM users WHERE id=${googleUser.user.id}`), 't');
  await exchange(first, 401);
  const googleStatus = `/api/admin/users/${googleUser.user.id}/status`;
  await request('auth', 'PATCH', googleStatus, { status: 'BLOCKED' });
  assert.equal((await oauth(googleProfile)).error, 'account_unavailable');
  await request('auth', 'PATCH', googleStatus, { status: 'ACTIVE' });
  const changedEmail = await exchange(await oauth({ ...googleProfile, email: 'changed-google@example.test' }));
  assert.equal(changedEmail.user.id, googleUser.user.id);
  const expired = await oauth({ ...googleProfile });
  await sql("UPDATE auth_codes SET expires_at = CURRENT_TIMESTAMP - interval '1 second' WHERE purpose='EXCHANGE' AND used_at IS NULL");
  await exchange(expired, 401);
  const oneTime = await oauth(googleProfile);
  const exchanges = await Promise.all([1, 2].map(() => fetch(base('auth') + '/api/auth/google/exchange', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ code: oneTime.code, codeVerifier: oneTime.verifier }),
  }).then(r => r.status)));
  assert.deepEqual(exchanges.sort(), [200, 401]);
  console.log('Google: reject invalid signature/issuer/audience/expiry/nonce/state');
  for (const bad of ['badSignature', 'badIssuer', 'badAudience', 'expired', 'badNonce']) {
    const invalid = await oauth({ ...googleProfile, [bad]: true });
    assert.equal(invalid.code, null, bad);
    assert.equal(invalid.error, 'google_login_failed', bad);
  }
  assert.equal((await oauth(googleProfile, { badState: true })).error, 'google_login_failed');
  assert.equal((await oauth({ sub: 'unverified-user', email: 'unverified@example.test', email_verified: false })).error, 'google_email_not_verified');

  console.log('Google: explicit account linking, preserve userId, reject identity takeover');
  const aliceGoogle = { sub: 'google-alice', email: 'alice@example.test' };
  assert.equal((await oauth(aliceGoogle)).error, 'account_link_required');
  const verifier = randomBytes(32).toString('base64url');
  const challenge = createHash('sha256').update(verifier).digest('base64url');
  await request('auth', 'POST', '/api/auth/google/link/start', { password: 'wrong-password', codeChallenge: challenge }, 401, alice.accessToken);
  const link = await request('auth', 'POST', '/api/auth/google/link/start', { password, codeChallenge: challenge }, 200, alice.accessToken);
  const linkedResult = await oauth(aliceGoogle, { linkUrl: link.authorizationUrl });
  const linked = await exchange(linkedResult, 200, verifier);
  assert.equal(linked.user.id, alice.user.id);
  assert.equal(linked.user.googleLinked, true);
  const googleAliceLogin = await exchange(await oauth(aliceGoogle));
  assert.equal(googleAliceLogin.user.id, alice.user.id);
  const bobLink = await request('auth', 'POST', '/api/auth/google/link/start', { password, codeChallenge: challenge }, 200, bob.accessToken);
  assert.equal((await oauth(aliceGoogle, { linkUrl: bobLink.authorizationUrl })).error, 'google_already_linked');
  await request('auth', 'POST', '/api/auth/google/link/start', { password, codeChallenge: challenge }, 409, alice.accessToken);
  return { alice, bob, googleUser };
}
module.exports = { runAuthScenarios };
