/* Chạy bốn service thật với PostgreSQL riêng. Chỉ dùng module có sẵn của Node.js.
 * node BE/tests/integration.cjs          : build + unit/API tests + integration
 * node BE/tests/integration.cjs --no-build : dùng các JAR đã build
 * PG_BIN trỏ tới thư mục chứa initdb/pg_ctl/psql nếu không nằm trong PATH.
 */
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { generateKeyPairSync, randomUUID } = require('node:crypto');
const { createServer: createTcpServer } = require('node:net');
const { mkdirSync, openSync, writeFileSync } = require('node:fs');
const { join, resolve } = require('node:path');
const { token } = require('./local-auth.cjs');
const { createGoogleFixture } = require('./google-fixture.cjs');
const { runAuthScenarios } = require('./auth-scenarios.cjs');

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
  const sql = statement => new Promise((accept, reject) => {
    let data = '';
    // stdin UTF-8 tránh mất dấu tiếng Việt khi psql đọc argv qua code page Windows.
    const child = spawn(pg('psql'), ['-h', '127.0.0.1', '-p', String(pgPort), '-U', 'booking', '-d', 'booking_test', '-v', 'ON_ERROR_STOP=1', '-At', '-f', '-'],
      { windowsHide: true, env: { ...process.env, PGCLIENTENCODING: 'UTF8' } });
    child.stdin.end(Buffer.from(statement, 'utf8'));
    child.stdout.on('data', chunk => data += chunk);
    child.stderr.on('data', chunk => process.stderr.write(chunk));
    child.once('error', reject);
    child.once('exit', code => code === 0 ? accept(data.trim()) : reject(new Error('SQL fixture failed')));
  });
  await run(pg('psql'), ['-h', '127.0.0.1', '-p', String(pgPort), '-U', 'booking', '-d', 'postgres', '-c', 'CREATE DATABASE booking_test']);

  const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const kid = randomUUID();
  const keyFile = join(work, 'auth-signing-key.json');
  writeFileSync(keyFile, JSON.stringify({ ...privateKey.export({ format: 'jwk' }), kid, use: 'sig', alg: 'RS256' }), { mode: 0o600 });
  const google = await createGoogleFixture();
  auth = google.server;
  const ports = { auth: await freePort(), trips: await freePort(), booking: await freePort(), employees: await freePort() };
  const base = name => `http://127.0.0.1:${ports[name]}`;
  const issuer = base('auth');
  function jwt(role, audience = ['trip-service', 'employee-service', 'booking-service']) {
    return token(privateKey, kid, role, audience, issuer);
  }
  let admin = jwt('ADMIN');
  const jwks = `${issuer}/.well-known/jwks.json`;
  const env = { ...process.env, DB_URL: `jdbc:postgresql://127.0.0.1:${pgPort}/booking_test`,
    SPRING_DATASOURCE_URL: `jdbc:postgresql://127.0.0.1:${pgPort}/booking_test`, DB_USERNAME: 'booking', DB_PASSWORD: '',
    DB_USERNAME_LOCAL: 'booking', DB_PASSWORD_LOCAL: '', TEST_DB_URL: `jdbc:postgresql://127.0.0.1:${pgPort}/booking_test`,
    TEST_DB_USERNAME: 'booking', TEST_DB_PASSWORD: '', TRIP_JWT_ISSUER: issuer, TRIP_JWT_JWKS_URI: jwks,
    EMPLOYEE_JWT_ISSUER: issuer, EMPLOYEE_JWT_JWKS_URI: jwks, JWT_ISSUER: issuer, JWT_JWKS_URI: jwks,
    AUTH_ISSUER: issuer, AUTH_PUBLIC_URL: issuer, AUTH_KEY_FILE: keyFile,
    AUTH_FRONTEND_CALLBACK_URL: `${google.origin}/frontend-callback`, GOOGLE_LOGIN_ENABLED: 'true',
    GOOGLE_CLIENT_ID: 'google-test-client', GOOGLE_CLIENT_SECRET: 'google-test-secret',
    AUTH_GOOGLE_ISSUER: google.origin, AUTH_GOOGLE_AUTHORIZATION_URI: `${google.origin}/authorize`,
    AUTH_GOOGLE_TOKEN_URI: `${google.origin}/token`, AUTH_GOOGLE_JWK_SET_URI: `${google.origin}/keys`,
    AUTH_GOOGLE_USER_INFO_URI: `${google.origin}/userinfo`,
    AUTH_ADMIN_USERNAME: 'integration-admin', AUTH_ADMIN_PASSWORD: 'Integration-admin-1234', AUTH_ADMIN_EMAIL: 'admin@example.test' };
  if (!process.argv.includes('--no-build')) {
    for (const service of ['AuthService', 'TripService', 'booking-service', 'employee-service']) {
      console.log(`Build/test ${service}`);
      const log = openSync(join(work, `${service}-build.log`), 'w');
      const command = process.platform === 'win32' ? 'cmd.exe' : 'mvn';
      const serviceFolder = resolve(root, 'BE', service);
      const buildFolder = resolve(serviceFolder, 'target');
      assert.ok(buildFolder.startsWith(resolve(root, 'BE') + require('node:path').sep));
      assert.equal(require('node:path').basename(buildFolder), 'target');
      const args = process.platform === 'win32' ? ['/d', '/s', '/c', 'mvn -B clean package'] : ['-B', 'clean', 'package'];
      await run(command, args, { cwd: serviceFolder, env, stdio: ['ignore', log, log] });
    }
  }
  async function start(service, name, extra = {}) {
    const log = openSync(join(work, `${service}.log`), 'w');
    const child = spawn('java', ['-Xmx256m', '-jar', join(root, 'BE', service, 'target', service === 'booking-service' ? 'booking-0.0.1-SNAPSHOT.jar' : `${service}-0.0.1-SNAPSHOT.jar`)],
      { windowsHide: true, env: { ...env, SERVER_PORT: String(ports[name]), ...extra }, stdio: ['ignore', log, log] });
    children.push(child);
    let launchError;
    child.once('error', error => launchError = error);
    for (let attempt = 0; attempt < 180; attempt++) {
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
  const authProcess = await start('AuthService', 'auth'); // Cùng thứ tự Compose: Auth chạy migration trước.
  // Giữ users/ID/bootstrap; chỉ dọn dữ liệu xe/chuyến/đơn demo trong database thử này.
  await sql('TRUNCATE order_seats, orders, trip_seat_holds, bus_employees, trips, buses, employees RESTART IDENTITY CASCADE');
  await sql("INSERT INTO users(username,password_hash,role) VALUES ('integration-client','unused','CLIENT')");
  for (let attempt = 0; attempt < 30; attempt++) {
    const response = await fetch(base('auth') + '/api/auth/login', { method: 'POST',
      headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ username: env.AUTH_ADMIN_USERNAME, password: env.AUTH_ADMIN_PASSWORD }) });
    if (response.status === 200) { admin = (await response.json()).accessToken; break; }
    if (attempt === 29) throw new Error('AuthService bootstrap did not become ready');
    await sleep(250);
  }
  const bookingProcess = await start('booking-service', 'booking');
  await start('TripService', 'trips');
  await start('employee-service', 'employees', { DASHBOARD_ORDERS_STATS_URL: `${base('booking')}/api/v1/orders/stats`, DASHBOARD_BUSES_STATS_URL: `${base('trips')}/api/buses/stats` });
  const accounts = await runAuthScenarios({ request, base, sql, google });
  console.log('Auth: persistent signing key and password login without Google configuration');
  const keyBefore = await request('auth', 'GET', '/.well-known/jwks.json', undefined, 200, '');
  await new Promise(done => { authProcess.once('exit', done); authProcess.kill(); });
  await start('AuthService', 'auth', { GOOGLE_LOGIN_ENABLED: 'false', GOOGLE_CLIENT_ID: '', GOOGLE_CLIENT_SECRET: '' });
  assert.deepEqual(await request('auth', 'GET', '/.well-known/jwks.json', undefined, 200, ''), keyBefore);
  assert.equal((await request('auth', 'GET', '/api/auth/providers', undefined, 200, '')).google, false);
  await request('auth', 'GET', `/api/auth/google/start?codeChallenge=${'a'.repeat(43)}`, undefined, 503, '');
  await request('auth', 'GET', '/api/auth/me', undefined, 200, accounts.alice.accessToken);
  const passwordOnly = await request('auth', 'POST', '/api/auth/login', { username: env.AUTH_ADMIN_USERNAME, password: env.AUTH_ADMIN_PASSWORD }, 200, '');
  admin = passwordOnly.accessToken;
  const driver = (n, role = 'Driver') => request('employees', 'POST', '/employees', { msnv: `EMP-${n}`, name: `Driver ${n}`, phone: `090${String(n).padStart(7, '0')}`, role, department: 'Điều hành', email: `driver${n}@example.test`, identityCard: `ID-${n}`, address: 'TP.HCM', startDate: '2026-01-01' }, 201);
  const bus = (n, seats = 22) => request('trips', 'POST', '/api/buses', { busCode: `BUS-${n}`, plateNumber: `51B-${n}`, type: 'Limousine', seatCount: seats, status: 'ACTIVE' }, 201);
  const d1 = await driver(1), d2 = await driver(2), b1 = await bus(1), b2 = await bus(2);
  assert.ok(d1.createdAt);
  const day = new Date(Date.now() + 10 * 86400000).toISOString().slice(0, 10);
  const form = (code, vehicle, person, time = '08:00', finish = '10:00', state = 'DRAFT') => ({ tripCode: code, busId: vehicle.id, driverId: person.id, departure: 'SGN', destination: 'DLT', departureDate: day, departureTime: time,
    endsAt: `${day}T${finish}:00+07:00`, price: 300000, status: state });
  const create = (body, expected = 201) => request('trips', 'POST', '/api/trips', body, expected);
  const change = (id, status, expected = 200) => request('trips', 'PATCH', `/api/trips/${id}/status`, { status }, expected);
  const t1 = await create(form('T1', b1, d1, '08:00', '10:00', 'OPEN'));
  console.log('B1: public search, JWT, seat layout');
  const publicTrip = await request('trips', 'GET', `/api/public/trips/${t1.id}`, undefined, 200, '');
  assert.equal(publicTrip.bus.seatLayoutVersion, 'ABC_ROW_V1');
  assert.equal(publicTrip.bus.plateNumber, undefined);
  assert.equal((await request('trips', 'GET', `/api/public/trips?from=sgn&date=${day}&times=morning&vehicles=limousine&size=1`, undefined, 200, '')).totalElements, 1);
  for (const [service, path] of [['trips', '/api/buses'], ['employees', '/employees'], ['booking', '/api/v1/orders']]) {
    await request(service, 'GET', path, undefined, 401, '');
    await request(service, 'GET', path, undefined, 403, jwt('CLIENT'));
    await request(service, 'GET', path, undefined, 401, jwt('ADMIN', ['wrong-service']));
    await request(service, 'POST', path, {}, 401, '');
    await request(service, 'POST', path, {}, 403, jwt('CLIENT'));
  }
  const preflight = await fetch(`${base('booking')}/api/v1/orders`, { method: 'OPTIONS', headers: {
    Origin: 'http://localhost:3000', 'Access-Control-Request-Method': 'POST', 'Access-Control-Request-Headers': 'authorization,content-type',
  } });
  assert.equal(preflight.status, 200);
  assert.equal(preflight.headers.get('access-control-allow-origin'), 'http://localhost:3000');
  checks++;
  console.log('B3: overlap, touching intervals, driver reasons');
  await create(form('BUS-OVERLAP', b1, d2, '09:00', '11:00', 'OPEN'), 409);
  await create(form('DRIVER-OVERLAP', b2, d1, '09:00', '11:00', 'OPEN'), 409);
  const t2 = await create(form('T2', b1, d1, '10:00', '12:00', 'OPEN'));
  console.log('Authorization: customer ownership, immutable userId, admin-only payment');
  const customerOrder = await request('booking', 'POST', '/api/v1/customer/orders', {
    tripId: t2.id, userId: accounts.bob.user.id, customerName: 'Alice', customerPhone: '0900000000', seats: ['1C1'],
  }, 201, accounts.alice.accessToken);
  assert.equal(customerOrder.userId, accounts.alice.user.id);
  await request('booking', 'GET', `/api/v1/customer/orders/${customerOrder.id}`, undefined, 200, accounts.alice.accessToken);
  await request('booking', 'GET', `/api/v1/customer/orders/${customerOrder.id}`, undefined, 404, accounts.bob.accessToken);
  await request('booking', 'DELETE', `/api/v1/customer/orders/${customerOrder.id}`, undefined, 404, accounts.bob.accessToken);
  await request('booking', 'PATCH', `/api/v1/orders/${customerOrder.id}/pay`, undefined, 403, accounts.alice.accessToken);
  assert.equal((await request('booking', 'GET', '/api/v1/customer/orders', undefined, 200, accounts.alice.accessToken)).totalElements, 1);
  assert.equal((await request('booking', 'GET', '/api/v1/customer/orders', undefined, 200, accounts.bob.accessToken)).totalElements, 0);
  await request('booking', 'DELETE', `/api/v1/customer/orders/${customerOrder.id}`, undefined, 204, accounts.alice.accessToken);
  const googleOrder = await request('booking', 'POST', '/api/v1/customer/orders', {
    tripId: t2.id, customerName: 'Google User', customerPhone: '0900000000', seats: ['1C1'],
  }, 201, accounts.googleUser.accessToken);
  assert.equal(googleOrder.userId, accounts.googleUser.user.id);
  await request('booking', 'DELETE', `/api/v1/customer/orders/${googleOrder.id}`, undefined, 204, accounts.googleUser.accessToken);
  const query = new URLSearchParams({ startsAt: `${day}T09:00:00+07:00`, endsAt: `${day}T10:00:00+07:00` });
  const drivers = await request('trips', 'GET', `/api/trips/drivers?${query}`);
  assert.match(drivers.find(d => d.driverId === d1.id).reason, /T1/);
  console.log('B2: holds, frozen ticket price, compatible vehicle, refund and history');
  const owner = randomUUID();
  const holdPath = `/api/trips/${t1.id}/holds/1A1`;
  await request('trips', 'PUT', holdPath, { ownerToken: owner });
  await request('trips', 'PUT', holdPath, { ownerToken: randomUUID() }, 409);
  await change(t1.id, 'DRAFT', 409);
  await change(t1.id, 'CANCELLED', 409);
  await request('trips', 'DELETE', `/api/trips/${t1.id}`, undefined, 409);
  const t1form = form('T1', b1, d1, '08:00', '10:00', 'OPEN');
  await request('trips', 'PUT', `/api/trips/${t1.id}`, { ...t1form, busId: b2.id }, 409);
  assert.equal((await request('trips', 'GET', `/api/public/trips/${t1.id}`, undefined, 200, '')).availableSeats, 21);
  const orderBody = { tripId: t1.id, userId: 1, customerName: 'Khách thử', customerPhone: '0900000000', seats: ['1A1'], holdOwnerToken: owner };
  await request('booking', 'POST', '/api/v1/orders', { ...orderBody, holdOwnerToken: randomUUID() }, 409);
  const order = await request('booking', 'POST', '/api/v1/orders', orderBody, 201);
  await request('trips', 'PUT', `/api/trips/${t1.id}`, { ...t1form, busId: b2.id }, 409); // đơn PENDING cũng giữ ghế
  await request('booking', 'PATCH', `/api/v1/orders/${order.id}/pay`);
  await request('trips', 'PUT', `/api/trips/${t1.id}`, { ...t1form, destination: 'HAN' }, 409);
  await request('trips', 'PUT', `/api/trips/${t1.id}`, { ...t1form, price: 400000 });
  assert.equal((await request('booking', 'GET', `/api/v1/orders/${order.id}`)).totalPrice, 300000);
  await request('trips', 'PUT', `/api/trips/${t1.id}`, { ...t1form, busId: b2.id, price: 400000 });
  const smallBus = await bus(3, 12);
  await request('trips', 'PUT', `/api/trips/${t1.id}`, { ...t1form, busId: smallBus.id }, 409);
  const laterOrder = await request('booking', 'POST', '/api/v1/orders', { ...orderBody, seats: ['1B1'] }, 201);
  assert.equal(laterOrder.totalPrice, 400000);
  await request('booking', 'DELETE', `/api/v1/orders/${laterOrder.id}`, undefined, 204);
  await request('booking', 'DELETE', `/api/v1/orders/${order.id}`, undefined, 204);
  await change(t1.id, 'CANCELLED', 409);
  console.log('B5: Vietnam date/UTC limits, receipts, refunds, daily/monthly, empty period');
  const paidDay = '2026-11-30';
  await sql(`UPDATE orders SET paid_at = '2026-11-29T17:00:00Z', booking_date = '2026-11-30 00:00:00' WHERE id = ${order.id}`);
  const boundary = await request('booking', 'POST', '/api/v1/orders', { ...orderBody, tripId: t2.id, seats: ['1A1', '1B1'] }, 201);
  await request('booking', 'PATCH', `/api/v1/orders/${boundary.id}/pay`);
  await sql(`UPDATE orders SET paid_at = '2026-11-30T17:00:00Z', booking_date = '2026-12-01 00:00:00' WHERE id = ${boundary.id}`);
  let stats = await request('employees', 'GET', `/dashboard/stats?from=${paidDay}&to=${paidDay}`);
  assert.equal(stats.revenueVnd, 300000);
  assert.equal(stats.ticketsSold, 1);
  assert.equal(stats.refundDue, 300000);
  assert.ok(stats.recentOrders.some(recent => recent.pnrCode === order.pnrCode));
  assert.equal(stats.daily.length, 1);
  assert.equal(stats.monthly.length, 1);
  const confirm = `/api/trips/${t1.id}/refunds/${order.id}/confirmation`;
  await request('trips', 'PUT', confirm, { reference: 'BANK-TEST-1' }, 204);
  await request('trips', 'PUT', confirm, { reference: 'BANK-TEST-1' }, 204);
  await request('trips', 'PUT', confirm, { reference: 'OTHER' }, 409);
  await sql(`UPDATE orders SET refund_confirmed_at = '2026-11-30T16:59:59Z' WHERE id = ${order.id}`);
  stats = await request('employees', 'GET', `/dashboard/stats?from=${paidDay}&to=${paidDay}`);
  assert.equal(stats.revenueVnd, 0);
  assert.equal(stats.refundedVnd, 300000);
  assert.equal(stats.refundDue, 0);
  assert.equal(stats.daily[0].revenueVnd, 0);
  const nextDay = await request('employees', 'GET', '/dashboard/stats?from=2026-12-01&to=2026-12-01');
  assert.equal(nextDay.revenueVnd, 600000);
  assert.equal(nextDay.ticketsSold, 2); // đếm ghế, không đếm đơn
  await change(t1.id, 'CANCELLED');
  await request('trips', 'DELETE', `/api/trips/${t1.id}`, undefined, 409);
  const empty = await request('employees', 'GET', '/dashboard/stats?from=2000-01-01&to=2000-01-02');
  assert.equal(empty.revenueVnd, 0);
  assert.equal(empty.ticketsSold, 0);
  assert.equal(empty.daily.length, 2);
  await request('employees', 'GET', '/dashboard/stats?from=2026-11-30', undefined, 400);
  await request('employees', 'GET', '/dashboard/stats?from=2026-11-30&to=2026-11-29', undefined, 400);
  console.log('B4: bus/employee protections and concurrent assignment');
  await request('trips', 'PATCH', `/api/buses/${b1.id}/status`, { status: 'MAINTENANCE' }, 409);
  await request('employees', 'PATCH', `/employees/${d1.id}/status`, { status: 'ON_LEAVE' }, 409);
  await request('employees', 'PUT', `/employees/${d1.id}`, { msnv: 'EMP-1', name: 'Driver 1', phone: d1.phone, role: 'Văn phòng' }, 409);
  await request('employees', 'DELETE', `/employees/${d1.id}`, undefined, 409);
  assert.equal((await request('employees', 'GET', '/employees/search?department=Điều%20hành&size=1')).totalElements, 2);
  // Hai request xuất phát cùng lúc. Chỉ một nhánh được phép commit thành công.
  async function race(openId, changeRequest, verify) {
    const statuses = await Promise.all([
      fetch(`${base('trips')}/api/trips/${openId}/open`, { method: 'POST', headers: { Authorization: `Bearer ${admin}` } }).then(r => r.status),
      changeRequest(),
    ]);
    assert.deepEqual(statuses.sort(), [200, 409]);
    checks++;
    await verify();
  }
  for (const kind of ['leave', 'role', 'bus']) {
    for (let repeat = 0; repeat < 3; repeat++) {
      const n = 10 + ['leave', 'role', 'bus'].indexOf(kind) * 3 + repeat;
      const d = await driver(n), b = await bus(n), formValue = form(`RACE-${n}`, b, d);
      const t = await create(formValue);
      const endpoint = kind === 'bus' ? `${base('trips')}/api/buses/${b.id}/status` : `${base('employees')}/employees/${d.id}${kind === 'leave' ? '/status' : ''}`;
      const payload = kind === 'bus' ? { status: 'MAINTENANCE' } : kind === 'leave' ? { status: 'ON_LEAVE' } : { msnv: `EMP-${n}`, name: d.name, phone: d.phone, role: 'Văn phòng' };
      await race(t.id, () => fetch(endpoint, { method: kind === 'role' ? 'PUT' : 'PATCH', headers: { Authorization: `Bearer ${admin}`, 'Content-Type': 'application/json' }, body: JSON.stringify(payload) }).then(r => r.status), async () => {
        assert.equal(await sql(`SELECT count(*) FROM trips t JOIN buses b ON b.id=t.bus_id JOIN employees e ON e.id=t.driver_id WHERE t.id=${t.id} AND t.status='OPEN' AND (b.status <> 'ACTIVE' OR e.status <> 'WORKING' OR lower(e.role) NOT IN ('driver','tài xế'))`), '0');
      });
    }
  }
  for (const resource of ['bus', 'driver']) {
    const n = resource === 'bus' ? 30 : 40;
    const da = await driver(n), db = await driver(n + 1), ba = await bus(n), bb = await bus(n + 1);
    const forms = [form(`CONCURRENT-${n}`, ba, da, '08:00', '10:00', 'OPEN'),
      form(`CONCURRENT-${n + 1}`, resource === 'bus' ? ba : bb, resource === 'driver' ? da : db, '09:00', '11:00', 'OPEN')];
    const results = await Promise.all(forms.map(body => fetch(`${base('trips')}/api/trips`, {
      method: 'POST', headers: { Authorization: `Bearer ${admin}`, 'Content-Type': 'application/json' }, body: JSON.stringify(body),
    }).then(r => r.status)));
    assert.deepEqual(results.sort(), [201, 409]);
    checks++;
  }
  console.log('B3: departure requires previous actual completion');
  const lateCancellation = await request('booking', 'POST', '/api/v1/customer/orders', {
    tripId: t2.id, customerName: 'Alice', customerPhone: '0900000000', seats: ['1C1'],
  }, 201, accounts.alice.accessToken);
  await sql(`UPDATE trips SET departure_date = CURRENT_DATE - 1 WHERE id IN (${t1.id},${t2.id}); UPDATE trips SET status='DEPARTED', bus_id=${b1.id} WHERE id=${t1.id}`);
  await request('booking', 'DELETE', `/api/v1/customer/orders/${lateCancellation.id}`, undefined, 409, accounts.alice.accessToken);
  assert.equal((await request('booking', 'GET', `/api/v1/customer/orders/${lateCancellation.id}`, undefined, 200, accounts.alice.accessToken)).status, 'PENDING');
  await change(t2.id, 'DEPARTED', 409); // giờ kết thúc dự kiến đã qua vẫn phải xác nhận hoàn thành
  await change(t1.id, 'COMPLETED');
  await change(t2.id, 'DEPARTED');
  await change(t2.id, 'COMPLETED');
  await request('trips', 'DELETE', `/api/trips/${t2.id}`, undefined, 409);
  await request('trips', 'PATCH', `/api/buses/${b1.id}/status`, { status: 'MAINTENANCE' });
  await request('employees', 'PATCH', `/employees/${d1.id}/status`, { status: 'ON_LEAVE' });
  const alerts = await request('employees', 'GET', `/dashboard/stats?from=${paidDay}&to=${paidDay}`);
  assert.ok(alerts.systemAlerts.some(alert => alert.id === 'alert-maintenance'));
  assert.ok(alerts.systemAlerts.some(alert => alert.id === 'alert-leave'));
  await run('node', [join(__dirname, '../employee-service/tests/dashboard-api-smoke.cjs')], {
    env: { ...env, EMPLOYEE_TEST_ADMIN_TOKEN: admin, EMPLOYEE_TEST_STAFF_TOKEN: jwt('STAFF'), EMPLOYEE_TEST_CLIENT_TOKEN: jwt('CLIENT') },
    stdio: 'inherit',
  });
  // Nguồn thật bị mất: Dashboard phải trả 503, không biến lỗi thành số 0.
  await new Promise(done => { bookingProcess.once('exit', done); bookingProcess.kill(); });
  await request('employees', 'GET', `/dashboard/stats?from=${paidDay}&to=${paidDay}`, undefined, 503);
  console.log(`PASS: ${checks} HTTP/concurrency checks; logs: ${work}`);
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
