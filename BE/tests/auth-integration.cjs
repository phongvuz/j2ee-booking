/* Chạy bốn service thật với PostgreSQL riêng. Chỉ dùng module có sẵn của Node.js.
 * node BE/tests/auth-integration.cjs          : build + unit/API tests + integration
 * node BE/tests/auth-integration.cjs --no-build : dùng các JAR đã build
 * --web thêm kiểm thử Next.js với bốn backend, cần npm --prefix FE/frontend run build trước.
 * --eureka thêm registry thật, kiểm tra đăng ký và Dashboard tìm service theo tên.
 * PG_BIN trỏ tới thư mục chứa initdb/pg_ctl/psql nếu không nằm trong PATH.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { generateKeyPairSync, randomUUID } = require('node:crypto');
const { createServer: createTcpServer } = require('node:net');
const { mkdirSync, openSync, writeFileSync } = require('node:fs');
const { join, resolve } = require('node:path');
const { token } = require('./local-auth.cjs');
const { testDatabases } = require('./service-databases.cjs');
const { createGoogleFixture } = require('./google-fixture.cjs');
const { runAuthScenarios } = require('./auth-scenarios.cjs');
const { waitForDiscovery, runDiscoveryScenarios } = require('./discovery-scenarios.cjs');

const root = resolve(__dirname, '../..');
const work = join(root, '.local-integration', new Date().toISOString().replace(/[:.]/g, '-'));
mkdirSync(work, { recursive: true });
const pgBin = process.env.PG_BIN || (process.platform === 'win32' ? 'C:/Program Files/PostgreSQL/18/bin' : '');
const pg = name => pgBin ? join(pgBin, name + (process.platform === 'win32' ? '.exe' : '')) : name;
const children = [];
const sleep = ms => new Promise(done => setTimeout(done, ms));
let pgStarted = false;
let auth;
let checks = 0;

function run(command, args, options = {}) {
  return new Promise((accept, reject) => {
    const child = spawn(command, args, { windowsHide: true, ...options });
    child.once('error', reject);
    child.once('exit', code => code === 0 ? accept() : reject(new Error(`${command} exited ${code}; see ${work}`)));
  });
}
async function freePort() {
  const server = createTcpServer();
  await new Promise(done => server.listen(0, '127.0.0.1', done));
  const port = server.address().port;
  await new Promise(done => server.close(done));
  return port;
}

async function main() {
  const pgPort = await freePort();
  const pgData = join(work, 'postgres');
  const pgLog = openSync(join(work, 'postgres-init.log'), 'w');
  await run(pg('initdb'), ['-D', pgData, '-U', 'booking', '-A', 'trust', '--encoding=UTF8', '--locale=C'], { stdio: ['ignore', pgLog, pgLog] });
  await run(pg('pg_ctl'), ['-D', pgData, '-l', join(work, 'postgres.log'), '-o', `-h 127.0.0.1 -p ${pgPort}`, '-w', 'start']);
  pgStarted = true;
  const databases = await testDatabases(pg('psql'), pgPort);
  const sql = statement => databases.sql('auth', statement);
  const testTripDb = databases.env('trips');

  const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const kid = randomUUID();
  const keyFile = join(work, 'auth-signing-key.json');
  writeFileSync(keyFile, JSON.stringify({ ...privateKey.export({ format: 'jwk' }), kid, use: 'sig', alg: 'RS256' }), { mode: 0o600 });
  const google = await createGoogleFixture();
  auth = google.server;
  const webEnabled = process.argv.includes('--web');
  const eurekaEnabled = process.argv.includes('--eureka');
  const ports = { auth: await freePort(), trips: await freePort(), booking: await freePort(), employees: await freePort(),
    eureka: eurekaEnabled ? await freePort() : 0, web: webEnabled ? await freePort() : 0 };
  const base = name => `http://127.0.0.1:${ports[name]}`;
  const issuer = base('auth');
  const frontendCallback = webEnabled ? base('web') + '/auth/callback' : google.origin + '/frontend-callback';
  const vnpaySecret = 'local-vnpay-integration-key';
  function jwt(role, audience = ['trip-service', 'employee-service', 'booking-service']) {
    return token(privateKey, kid, role, audience, issuer);
  }
  let admin = jwt('ADMIN');
  const jwks = `${issuer}/.well-known/jwks.json`;
  const env = { ...process.env, TEST_DB_URL: testTripDb.DB_URL, TEST_DB_USERNAME: testTripDb.DB_USERNAME, TEST_DB_PASSWORD: '',
    EUREKA_ENABLED: String(eurekaEnabled), EUREKA_SERVER_URL: `${base('eureka')}/eureka/`,
    EUREKA_INSTANCE_HOSTNAME: '127.0.0.1', EUREKA_FETCH_INTERVAL_SECONDS: '2',
    SPRING_CLOUD_LOADBALANCER_CACHE_ENABLED: 'false',
    INTERNAL_SERVICE_TOKEN: randomUUID(), TRIP_JWT_ISSUER: issuer, TRIP_JWT_JWKS_URI: jwks,
    EMPLOYEE_JWT_ISSUER: issuer, EMPLOYEE_JWT_JWKS_URI: jwks, JWT_ISSUER: issuer, JWT_JWKS_URI: jwks, BOOKING_JWT_ISSUER: issuer, BOOKING_JWT_JWKS_URI: jwks,
    AUTH_ISSUER: issuer, AUTH_PUBLIC_URL: issuer, AUTH_KEY_FILE: keyFile,
    AUTH_FRONTEND_CALLBACK_URL: frontendCallback, GOOGLE_LOGIN_ENABLED: 'true',
    GOOGLE_CLIENT_ID: 'google-test-client', GOOGLE_CLIENT_SECRET: 'google-test-secret',
    AUTH_GOOGLE_ISSUER: google.origin, AUTH_GOOGLE_AUTHORIZATION_URI: `${google.origin}/authorize`,
    AUTH_GOOGLE_TOKEN_URI: `${google.origin}/token`, AUTH_GOOGLE_JWK_SET_URI: `${google.origin}/keys`,
    AUTH_GOOGLE_USER_INFO_URI: `${google.origin}/userinfo`,
    AUTH_ADMIN_USERNAME: 'integration-admin', AUTH_ADMIN_PASSWORD: 'Integration-admin-1234', AUTH_ADMIN_EMAIL: 'admin@example.test' };
  if (!process.argv.includes('--no-build')) {
    for (const service of [...(eurekaEnabled ? ['EurekaServer'] : []), 'AuthService', 'TripService', 'BookingService', 'EmployeeService']) {
      console.log(`Build/test ${service}`);
      const log = openSync(join(work, `${service}-build.log`), 'w');
      const command = process.platform === 'win32' ? 'cmd.exe' : 'mvn';
      const serviceFolder = resolve(root, 'BE', service);
      const buildFolder = resolve(serviceFolder, 'target');
      assert.ok(buildFolder.startsWith(resolve(root, 'BE') + require('node:path').sep));
      assert.equal(require('node:path').basename(buildFolder), 'target');
      const args = process.platform === 'win32' ? ['/d', '/s', '/c', 'mvn -B clean package'] : ['-B', 'clean', 'package'];
      await run(command, args, { cwd: serviceFolder, env: { ...env, EUREKA_ENABLED: 'false' }, stdio: ['ignore', log, log] });
    }
  }
  async function start(service, name, extra = {}) {
    const log = openSync(join(work, `${service}.log`), 'w');
    const artifact = { BookingService: 'booking', EmployeeService: 'employee-service' }[service] ?? service;
    const child = spawn('java', ['-Xmx256m', '-XX:ActiveProcessorCount=2', '-XX:TieredStopAtLevel=1', '-jar',
      join(root, 'BE', service, 'target', `${artifact}-0.0.1-SNAPSHOT.jar`)],
      { windowsHide: true, env: { ...env, ...databases.env(name), TRIP_INTERNAL_URL: base('trips'),
        BOOKING_INTERNAL_URL: base('booking'), EMPLOYEE_INTERNAL_URL: base('employees'), AUTH_INTERNAL_URL: base('auth'), SERVER_PORT: String(ports[name]), ...extra }, stdio: ['ignore', log, log] });
    children.push(child);
    let launchError;
    child.once('error', error => launchError = error);
    for (let attempt = 0; attempt < 360; attempt++) {
      if (launchError || child.exitCode !== null || child.signalCode !== null) throw launchError || new Error(`${service} stopped; see ${work}`);
      try { await fetch(base(name), { signal: AbortSignal.timeout(500) }); return child; } catch { await sleep(500); }
    }
    throw new Error(`${service} startup timed out; see ${work}`);
  }
  async function request(service, method, path, body, expected = 200, accessToken = admin) {
    const response = await fetch(base(service) + path, { method,
      headers: { ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}), ...(body === undefined ? {} : { 'Content-Type': 'application/json' }) },
      body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(15000) });
    const text = await response.text();
    assert.equal(response.status, expected, `${method} ${path}: ${text}`);
    checks++;
    const payload = text ? JSON.parse(text) : null;
    return service === 'employees' && payload && 'data' in payload ? payload.data : payload;
  }
  if (eurekaEnabled) await start('EurekaServer', 'eureka', {
    EUREKA_SERVER_USE_READ_ONLY_RESPONSE_CACHE: 'false',
  });
  const authProcess = await start('AuthService', 'auth'); // Auth chạy migration trước các service nghiệp vụ.
  await databases.sql('auth', "INSERT INTO users(username,password_hash,role) VALUES ('integration-client','unused','CLIENT')");
  for (let attempt = 0; attempt < 30; attempt++) {
    const response = await fetch(base('auth') + '/api/auth/login', { method: 'POST',
      headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ username: env.AUTH_ADMIN_USERNAME, password: env.AUTH_ADMIN_PASSWORD }) });
    if (response.status === 200) { admin = (await response.json()).accessToken; break; }
    if (attempt === 29) throw new Error('AuthService bootstrap did not become ready');
    await sleep(250);
  }
  await start('BookingService', 'booking', webEnabled ? { VNPAY_TMN_CODE: 'TESTSHOP', VNPAY_HASH_SECRET: vnpaySecret,
    VNPAY_RETURN_URL: base('web') + '/success', VNPAY_PAYMENT_URL: 'https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html', BOOKING_MAIL_ENABLED: 'false' } : {});
  await start('TripService', 'trips');
  await start('EmployeeService', 'employees', {
    DASHBOARD_ORDERS_STATS_URL: eurekaEnabled ? '' : `${base('booking')}/api/v1/orders/stats`,
    DASHBOARD_BUSES_STATS_URL: eurekaEnabled ? '' : `${base('trips')}/api/buses/stats`,
  });
  await databases.verify();
  if (eurekaEnabled) await waitForDiscovery({ base, admin });
  const accounts = await runAuthScenarios({ request, base, sql, google, frontendCallback });
  if (webEnabled) {
    const frontend = join(root, 'FE', 'frontend');
    const log = openSync(join(work, 'next.log'), 'w');
    const web = spawn(process.execPath, [join(frontend, 'node_modules/next/dist/bin/next'), 'start', '--hostname', '127.0.0.1', '--port', String(ports.web)], {
      cwd: frontend, windowsHide: true, stdio: ['ignore', log, log], env: { ...process.env, APP_ORIGIN: base('web'), AUTH_SERVICE_URL: base('auth'),
        AUTH_PUBLIC_URL: base('auth'), TRIP_SERVICE_URL: base('trips'), BOOKING_SERVICE_URL: base('booking'), EMPLOYEE_SERVICE_URL: base('employees') },
    });
    children.push(web);
    for (let attempt = 0; ; attempt++) {
      try { if ((await fetch(base('web') + '/api/auth/providers', { signal: AbortSignal.timeout(1500) })).ok) break; } catch {}
      if (attempt === 40 || web.exitCode !== null) throw new Error('Next.js did not start, see next.log');
      await sleep(250);
    }
  }
  console.log('Auth merge: customer URLs and ownership use the new Booking packages');
  const driver = await request('employees', 'POST', '/employees', { msnv: 'AUTH-DRIVER', name: 'Auth Driver', role: 'Driver', phone: '0908888888' }, 201);
  const bus = await request('trips', 'POST', '/api/buses', { busCode: 'AUTH-BUS', plateNumber: '51B-888.88', type: 'Limousine', seatCount: 22, status: 'ACTIVE' }, 201);
  const day = new Date(Date.now() + 10 * 86400000).toISOString().slice(0, 10);
  const trip = await request('trips', 'POST', '/api/trips', { tripCode: 'AUTH-TRIP', busId: bus.id, driverId: driver.id,
    departure: 'SGN', destination: 'DLT', departureDate: day, departureTime: '08:00', endsAt: `${day}T10:00:00+07:00`, price: 300000, status: 'OPEN' }, 201);
  if (webEnabled) {
    const { runWebScenarios } = require('./web-scenarios.cjs');
    await runWebScenarios({ request, base, google, vnpaySecret, trip, adminPassword: env.AUTH_ADMIN_PASSWORD, bob: accounts.bob.user.id });
  }
  const owner = randomUUID();
  await request('trips', 'PUT', `/api/trips/${trip.id}/holds/1A1`, { ownerToken: owner });
  const order = await request('booking', 'POST', '/api/v1/customer/orders', { tripId: trip.id,
    customerName: 'Alice', customerPhone: '0900000000', seats: ['1A1'], holdOwnerToken: owner, userId: accounts.bob.user.id }, 201, accounts.alice.accessToken);
  assert.equal(order.userId, accounts.alice.user.id);
  await request('booking', 'GET', `/api/v1/customer/orders/${order.id}`, undefined, 200, accounts.alice.accessToken);
  await request('booking', 'GET', `/api/v1/customer/orders/${order.id}`, undefined, 404, accounts.bob.accessToken);
  await request('booking', 'DELETE', `/api/v1/customer/orders/${order.id}`, undefined, 404, accounts.bob.accessToken);
  await databases.sql('trips', `UPDATE trips SET departure_date = CURRENT_DATE - 1 WHERE id=${trip.id}`);
  await request('booking', 'DELETE', `/api/v1/customer/orders/${order.id}`, undefined, 409, accounts.alice.accessToken);
  await request('booking', 'DELETE', `/api/v1/orders/${order.id}`, undefined, 409, accounts.alice.accessToken);
  const password = 'Role-test-password-123';
  const roles = await request('auth', 'POST', '/api/auth/register', { username: 'roles-test', email: 'roles@example.test', fullName: 'Role Test', password }, 201, '');
  const rolePath = `/api/admin/users/${roles.user.id}/role`;
  await request('auth', 'PATCH', rolePath, { role: 'STAFF' }, 403, roles.accessToken);
  await request('auth', 'PATCH', rolePath, { role: 'ADMIN' }, 403);
  assert.equal((await request('auth', 'PATCH', rolePath, { role: 'STAFF' })).role, 'STAFF');
  await request('auth', 'POST', '/api/auth/refresh', { refreshToken: roles.refreshToken }, 401, '');
  const staff = await request('auth', 'POST', '/api/auth/login', { username: 'roles-test', password }, 200, '');
  assert.equal(staff.user.role, 'STAFF');
  await request('booking', 'GET', '/api/v1/orders', undefined, 200, staff.accessToken);
  await request('trips', 'GET', '/api/buses', undefined, 403, staff.accessToken);
  await request('auth', 'PATCH', rolePath, { role: 'CLIENT' });
  await request('auth', 'GET', '/api/auth/me', undefined, 401, staff.accessToken);
  console.log('Auth: persistent signing key and password login without Google configuration');
  const keyBefore = await request('auth', 'GET', '/.well-known/jwks.json', undefined, 200, '');
  await new Promise(done => { authProcess.once('exit', done); authProcess.kill(); });
  await start('AuthService', 'auth', { GOOGLE_LOGIN_ENABLED: 'false', GOOGLE_CLIENT_ID: '', GOOGLE_CLIENT_SECRET: '' });
  assert.deepEqual(await request('auth', 'GET', '/.well-known/jwks.json', undefined, 200, ''), keyBefore);
  assert.equal((await request('auth', 'GET', '/api/auth/providers', undefined, 200, '')).google, false);
  await request('auth', 'GET', `/api/auth/google/start?codeChallenge=${'a'.repeat(43)}`, undefined, 503, '');
  if (webEnabled) {
    const webOrigin = base('web');
    const startPath = '/api/auth/google/start?next=%2Fprofile';
    const unavailable = await fetch(webOrigin + startPath, { redirect: 'manual' });
    assert.equal(unavailable.status, 307);
    assert.equal(unavailable.headers.get('cache-control'), 'no-store');
    assert.deepEqual(unavailable.headers.getSetCookie(), []);
    const retry = new URL(unavailable.headers.get('location'), webOrigin);
    assert.equal(retry.origin, webOrigin);
    assert.equal(retry.searchParams.get('authError'), 'unavailable');
    assert.equal(retry.searchParams.get('next'), '/profile');
    const loginPage = await fetch(retry);
    assert.equal(loginPage.status, 200);
    const html = await loginPage.text();
    assert.ok(html.includes(`href="${startPath}"`));
    assert.match(html, /Đăng nhập Google hiện chưa khả dụng/);
  }
  await request('auth', 'GET', '/api/auth/me', undefined, 200, accounts.alice.accessToken);
  await request('auth', 'POST', '/api/auth/login', { username: env.AUTH_ADMIN_USERNAME, password: env.AUTH_ADMIN_PASSWORD }, 200, '');
  if (eurekaEnabled) await runDiscoveryScenarios({ request, base });
  console.log(`PASS: ${checks} Auth/ownership HTTP checks; logs: ${work}`);
}

main().catch(error => { console.error(error); process.exitCode = 1; }).finally(async () => {
  for (const child of children) {
    if (child.exitCode === null && child.signalCode === null) {
      await new Promise(done => { child.once('exit', done); child.kill(); });
    }
  }
  if (auth) await new Promise(done => auth.close(done));
  if (pgStarted) await run(pg('pg_ctl'), ['-D', join(work, 'postgres'), '-m', 'fast', '-w', 'stop']);
  console.log('Stopped test services and PostgreSQL.');
});
