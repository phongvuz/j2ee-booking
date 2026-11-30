// Chỉ dùng khi phát triển/kiểm thử. Không phải dịch vụ Auth để triển khai thực tế.
const { generateKeyPairSync, randomUUID, sign, createPrivateKey, createPublicKey } = require('node:crypto');
const { createServer } = require('node:http');
const { writeFileSync, readFileSync } = require('node:fs');
const { tmpdir } = require('node:os');
const { join } = require('node:path');
const keyFile = join(tmpdir(), 'j2ee-test-signing-key.json');
const issuer = process.env.JWT_ISSUER || 'http://local-auth:8090';
const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');

function token(privateKey, kid, role, audience = ['trip-service', 'employee-service', 'booking-service'], tokenIssuer = issuer) {
  const now = Math.floor(Date.now() / 1000);
  const data = `${encode({ alg: 'RS256', typ: 'JWT', kid })}.${encode({
    iss: tokenIssuer, sub: `local-${role.toLowerCase()}`, role, aud: audience, iat: now, exp: now + 3600,
  })}`;
  return `${data}.${sign('RSA-SHA256', Buffer.from(data), privateKey).toString('base64url')}`;
}

if (require.main === module) {
  if (process.argv[2] === 'token') {
    const { pem, kid } = JSON.parse(readFileSync(keyFile, 'utf8'));
    console.log(token(createPrivateKey(pem), kid, process.argv[3] || 'ADMIN'));
  } else {
    const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
    const kid = randomUUID();
    writeFileSync(keyFile, JSON.stringify({ pem: privateKey.export({ format: 'pem', type: 'pkcs8' }), kid }), { mode: 0o600 });
    const keys = { keys: [{ ...createPublicKey(privateKey).export({ format: 'jwk' }), kid, use: 'sig', alg: 'RS256' }] };
    createServer((req, res) => {
      if (req.method !== 'GET' || req.url !== '/jwks.json') return res.writeHead(404).end();
      res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(keys));
    }).listen(Number(process.env.AUTH_PORT || 8090), process.env.AUTH_HOST || '127.0.0.1');
  }
}

module.exports = { token };
