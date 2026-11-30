// OIDC provider chỉ dùng trong kiểm thử; AuthService vẫn chạy bộ lọc OAuth/OIDC thật.
const { createServer } = require('node:http');
const { generateKeyPairSync, randomUUID, sign, createHash } = require('node:crypto');

async function createGoogleFixture() {
  const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const kid = randomUUID();
  const codes = new Map(), accessTokens = new Map();
  let profile = { sub: 'google-1', email: 'google1@example.test', name: 'Google User', email_verified: true };
  let origin;
  const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
  const server = createServer(async (req, res) => {
    const url = new URL(req.url, origin);
    const json = (status, body) => res.writeHead(status, { 'Content-Type': 'application/json' }).end(JSON.stringify(body));
    if (url.pathname === '/keys') return json(200, { keys: [{ ...publicKey.export({ format: 'jwk' }), kid, use: 'sig', alg: 'RS256' }] });
    if (url.pathname === '/authorize') {
      if (!url.searchParams.get('state') || !url.searchParams.get('nonce') || !url.searchParams.get('code_challenge')) {
        return json(400, { error: 'missing_state_nonce_or_pkce' });
      }
      const code = randomUUID();
      codes.set(code, { ...Object.fromEntries(url.searchParams), profile: { ...profile } });
      const callback = new URL(url.searchParams.get('redirect_uri'));
      callback.searchParams.set('code', code); callback.searchParams.set('state', url.searchParams.get('state'));
      return res.writeHead(302, { Location: callback.toString() }).end();
    }
    if (url.pathname === '/token' && req.method === 'POST') {
      const chunks = []; for await (const chunk of req) chunks.push(chunk);
      const data = new URLSearchParams(Buffer.concat(chunks).toString());
      const value = codes.get(data.get('code')); codes.delete(data.get('code'));
      if (!value || data.get('redirect_uri') !== value.redirect_uri
          || createHash('sha256').update(data.get('code_verifier') || '').digest('base64url') !== value.code_challenge
          || req.headers.authorization !== `Basic ${Buffer.from('google-test-client:google-test-secret').toString('base64')}`) {
        return json(400, { error: 'invalid_grant' });
      }
      const p = value.profile;
      const now = Math.floor(Date.now() / 1000);
      const claims = { iss: p.badIssuer ? 'https://wrong.example.test' : origin,
        aud: p.badAudience ? 'wrong-client' : value.client_id, sub: p.sub,
        iat: now, exp: p.expired ? now - 300 : now + 600,
        nonce: p.badNonce ? 'wrong-nonce' : value.nonce,
        email: p.email, email_verified: p.email_verified, name: p.name || 'Google User' };
      const body = `${encode({ alg: 'RS256', kid })}.${encode(claims)}`;
      let signature = sign('RSA-SHA256', Buffer.from(body), privateKey).toString('base64url');
      if (p.badSignature) signature = (signature[0] === 'A' ? 'B' : 'A') + signature.slice(1);
      const access = randomUUID(); accessTokens.set(access, claims);
      return json(200, { access_token: access, token_type: 'Bearer', expires_in: 600,
        scope: 'openid email profile', id_token: `${body}.${signature}` });
    }
    if (url.pathname === '/userinfo') {
      const value = accessTokens.get((req.headers.authorization || '').replace(/^Bearer /, ''));
      return value ? json(200, { sub: value.sub, email: value.email, email_verified: value.email_verified, name: value.name })
        : json(401, { error: 'invalid_token' });
    }
    return json(404, { error: 'not_found' });
  });
  await new Promise(done => server.listen(0, '127.0.0.1', done));
  origin = `http://127.0.0.1:${server.address().port}`;
  return { server, origin, setProfile(value) { profile = { email_verified: true, ...value }; } };
}
module.exports = { createGoogleFixture };
