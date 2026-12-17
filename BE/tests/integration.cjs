/* Chạy bốn service thật với PostgreSQL riêng. Chỉ dùng module có sẵn của Node.js.
 * node BE/tests/integration.cjs          : build + unit/API tests + integration
 * node BE/tests/integration.cjs --no-build : dùng các JAR đã build
 * PG_BIN trỏ tới thư mục chứa initdb/pg_ctl/psql nếu không nằm trong PATH.
 */
const assert = require('node:assert/strict');
const { spawn, spawnSync } = require('node:child_process');
const { createHmac, generateKeyPairSync, randomUUID } = require('node:crypto');
const { createServer: createTcpServer } = require('node:net');
const { createInterface } = require('node:readline');
const { mkdirSync, openSync, writeFileSync } = require('node:fs');
const { join, resolve } = require('node:path');
const { token } = require('./local-auth.cjs');
const { testDatabases } = require('./service-databases.cjs');

const root = resolve(__dirname, '../..');
const work = join(root, '.local-integration', new Date().toISOString().replace(/[:.]/g, '-'));
mkdirSync(work, { recursive: true });
const pgBin = process.env.PG_BIN || (process.platform === 'win32' ? 'C:/Program Files/PostgreSQL/18/bin' : '');
const pg = name => pgBin ? join(pgBin, name + (process.platform === 'win32' ? '.exe' : '')) : name;
const children = [];
const sleep = ms => new Promise(done => setTimeout(done, ms));
let pgStarted = false;
let smtp;
let checks = 0;

function javaHome() {
  if (process.env.JAVA_HOME) return process.env.JAVA_HOME;
  const result = spawnSync('java', ['-XshowSettings:properties', '-version'], { encoding: 'utf8', windowsHide: true });
  const home = result.stderr?.match(/^\s*java\.home\s*=\s*(.+)$/m)?.[1].trim();
  if (result.status !== 0 || !home) throw new Error('Set JAVA_HOME to Java 21 or newer.');
  return home;
}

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
  const home = javaHome();
  const java = join(home, 'bin', process.platform === 'win32' ? 'java.exe' : 'java');
  const pgPort = await freePort();
  const pgData = join(work, 'postgres');
  const pgLog = openSync(join(work, 'postgres-init.log'), 'w');
  await run(pg('initdb'), ['-D', pgData, '-U', 'booking', '-A', 'trust', '--encoding=UTF8', '--locale=C'], { stdio: ['ignore', pgLog, pgLog] });
  await run(pg('pg_ctl'), ['-D', pgData, '-l', join(work, 'postgres.log'), '-o', `-h 127.0.0.1 -p ${pgPort}`, '-w', 'start']);
  pgStarted = true;
  const databases = await testDatabases(pg('psql'), pgPort);
  const sql = statement => databases.sql('booking', statement);
  const testTripDb = databases.env('trips');

  const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const kid = randomUUID();
  const keyFile = join(work, 'auth-signing-key.json');
  writeFileSync(keyFile, JSON.stringify({ ...privateKey.export({ format: 'jwk' }), kid, use: 'sig', alg: 'RS256' }), { mode: 0o600 });
  const ports = { auth: await freePort(), trips: await freePort(), booking: await freePort(), employees: await freePort() };
  const base = name => `http://127.0.0.1:${ports[name]}`;
  const issuer = base('auth');
  function jwt(role, audience = ['trip-service', 'employee-service', 'booking-service']) {
    return token(privateKey, kid, role, audience, issuer);
  }
  const admin = jwt('ADMIN');
  const env = { ...process.env, EUREKA_ENABLED: 'false', JAVA_HOME: home, TEST_DB_URL: testTripDb.DB_URL, TEST_DB_USERNAME: testTripDb.DB_USERNAME, TEST_DB_PASSWORD: '',
    INTERNAL_SERVICE_TOKEN: randomUUID(), TRIP_JWT_ISSUER: issuer, TRIP_JWT_JWKS_URI: `${issuer}/.well-known/jwks.json`,
    EMPLOYEE_JWT_ISSUER: issuer, EMPLOYEE_JWT_JWKS_URI: `${issuer}/.well-known/jwks.json`,
    BOOKING_JWT_ISSUER: issuer, BOOKING_JWT_JWKS_URI: `${issuer}/.well-known/jwks.json` };
  if (!process.argv.includes('--no-build')) {
    for (const service of ['AuthService', 'TripService', 'booking-service', 'employee-service']) {
      console.log(`Build/test ${service}`);
      const log = openSync(join(work, `${service}-build.log`), 'w');
      const command = process.platform === 'win32' ? 'cmd.exe' : 'mvn';
      const args = process.platform === 'win32' ? ['/d', '/s', '/c', 'mvn -B clean package'] : ['-B', 'clean', 'package'];
      await run(command, args, { cwd: join(root, 'BE', service), env, stdio: ['ignore', log, log] });
    }
  }
  async function start(service, name, extra = {}) {
    const log = openSync(join(work, `${service}.log`), 'w');
    const child = spawn(java, ['-Xmx256m', '-XX:ActiveProcessorCount=2', '-XX:TieredStopAtLevel=1', '-jar',
      join(root, 'BE', service, 'target', service === 'booking-service' ? 'booking-0.0.1-SNAPSHOT.jar' : `${service}-0.0.1-SNAPSHOT.jar`)],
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
    if (!text) return null;
    const data = JSON.parse(text);
    return service === 'employees' && Object.hasOwn(data, 'data') ? data.data : data;
  }
  const vnpaySecret = 'test-only-vnpay-secret';
  const deliveredMail = [];
  const kafkaTest = process.argv.includes('--kafka');
  let rejectTicketOnce = kafkaTest;
  // SMTP cục bộ chỉ giữ thư trong bộ nhớ của bài test.
  smtp = createTcpServer(socket => {
    let message;
    socket.write('220 localhost SMTP test\r\n');
    createInterface({ input: socket }).on('line', line => {
      if (message) {
        if (line === '.') {
          deliveredMail.push(message.join('\n'));
          message = undefined;
          socket.write('250 OK\r\n');
        } else {
          message.push(line);
        }
      } else if (rejectTicketOnce && /^RCPT TO:.*sandbox@example\.test/i.test(line)) {
        rejectTicketOnce = false;
        socket.write('451 Temporary SMTP failure\r\n');
      } else if (line === 'DATA') {
        message = [];
        socket.write('354 End with a dot\r\n');
      } else if (line === 'QUIT') {
        socket.end('221 Bye\r\n');
      } else {
        socket.write('250 OK\r\n');
      }
    });
  });
  await new Promise(done => smtp.listen(0, '127.0.0.1', done));
  await start('AuthService', 'auth', { AUTH_ISSUER: issuer, AUTH_KEY_FILE: keyFile, GOOGLE_LOGIN_ENABLED: 'false' });
  const bookingProcess = await start('booking-service', 'booking', {
    VNPAY_TMN_CODE: 'TESTSHOP',
    VNPAY_HASH_SECRET: vnpaySecret,
    VNPAY_RETURN_URL: 'http://localhost:3000/success',
    BOOKING_MAIL_ENABLED: 'true', BOOKING_MAIL_FROM: 'booking@example.test',
    BOOKING_KAFKA_ENABLED: String(kafkaTest),
    BOOKING_SMTP_HOST: '127.0.0.1', BOOKING_SMTP_PORT: String(smtp.address().port),
    BOOKING_SMTP_AUTH: 'false', BOOKING_SMTP_STARTTLS: 'false', APP_MAIL_POLL_MS: '100',
  });
  await start('TripService', 'trips');
  await start('employee-service', 'employees', { DASHBOARD_ORDERS_STATS_URL: `${base('booking')}/api/v1/orders/stats`, DASHBOARD_BUSES_STATS_URL: `${base('trips')}/api/buses/stats` });
  await databases.verify();
  for (const [service, path] of [['auth', '/internal/accounts/count'], ['trips', '/internal/trips/1'],
    ['booking', '/internal/sales/1'], ['employees', '/internal/drivers']]) {
    await request(service, 'GET', path, undefined, 403);
  }
  await databases.sql('auth', "INSERT INTO users(username,password_hash,role) VALUES ('integration-client','unused','CLIENT')");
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
    const writePath = service === 'booking' ? `${path}/counter` : path;
    await request(service, 'POST', writePath, {}, 401, '');
    await request(service, 'POST', writePath, {}, 403, jwt('CLIENT'));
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
  const orderBody = { tripId: t1.id, customerName: 'Khách thử', customerPhone: '0900000000', seats: ['1A1'], holdOwnerToken: owner };
  await request('booking', 'POST', '/api/v1/orders', { ...orderBody, holdOwnerToken: randomUUID() }, 409);
  const simultaneous = await Promise.all([1, 2].map(() => fetch(base('booking') + '/api/v1/orders', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(orderBody),
    signal: AbortSignal.timeout(15000),
  })));
  assert.deepEqual(simultaneous.map(response => response.status).sort(), [201, 409]);
  const order = await simultaneous.find(response => response.status === 201).json();
  checks += simultaneous.length;
  assert.equal(order.userId, null);
  await request('trips', 'PUT', `/api/trips/${t1.id}`, { ...t1form, busId: b2.id }, 409); // đơn PENDING cũng giữ ghế
  await request('booking', 'POST', `/api/v1/orders/${order.id}/counter-payments`, { method: 'CASH' });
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
  async function setPaymentTime(orderId, instant, bookingDate) {
    await sql(`UPDATE orders SET booking_date = '${bookingDate}' WHERE id = ${orderId};
      UPDATE payment_receipts SET paid_at = '${instant}' WHERE order_id = ${orderId};
      UPDATE order_seats SET first_sold_at = '${instant}' WHERE order_id = ${orderId};`);
  }
  await setPaymentTime(order.id, '2026-11-29T17:00:00Z', '2026-11-30 00:00:00');
  const boundary = await request('booking', 'POST', '/api/v1/orders', { ...orderBody, tripId: t2.id, seats: ['1A1', '1B1'] }, 201);
  await request('booking', 'POST', `/api/v1/orders/${boundary.id}/counter-payments`, { method: 'CASH' });
  await setPaymentTime(boundary.id, '2026-11-30T17:00:00Z', '2026-12-01 00:00:00');
  let stats = await request('employees', 'GET', `/dashboard/stats?from=${paidDay}&to=${paidDay}`);
  assert.equal(stats.revenueVnd, 300000);
  assert.equal(stats.ticketsSold, 1);
  assert.equal(stats.refundDue, 300000);
  assert.ok(stats.recentOrders.some(recent => recent.pnrCode === order.pnrCode));
  assert.equal(stats.daily.length, 1);
  assert.equal(stats.monthly.length, 1);
  const cancelled = await request('booking', 'GET', `/api/v1/orders/${order.id}`);
  const [ticket] = cancelled.tickets;
  const [cancellation] = ticket.cancellations;
  const confirm = `/api/v1/orders/${order.id}/tickets/${ticket.id}/refunds/${cancellation.id}`;
  await request('booking', 'PUT', confirm, { method: 'CASH', actuallyRefunded: true });
  await request('booking', 'PUT', confirm, { method: 'CASH', actuallyRefunded: true });
  await request('booking', 'PUT', confirm, { method: 'BANK_TRANSFER', actuallyRefunded: true }, 409);
  await sql(`UPDATE ticket_cancellations SET refunded_at = '2026-11-30T16:59:59Z' WHERE id = ${cancellation.id}`);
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
        const saved = await request('trips', 'GET', '/api/trips/' + t.id);
        if (saved.status === 'OPEN') {
          const vehicle = await request('trips', 'GET', '/api/buses/' + b.id);
          const driverProfile = await request('employees', 'GET', '/employees/' + d.id);
          assert.equal(vehicle.status, 'ACTIVE');
          assert.equal(driverProfile.status, 'WORKING');
          assert.equal(driverProfile.role, 'Driver');
        }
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
  await databases.sql('trips', `UPDATE trips SET departure_date = CURRENT_DATE - 1 WHERE id IN (${t1.id},${t2.id}); UPDATE trips SET status='DEPARTED', bus_id=${b1.id} WHERE id=${t1.id}`);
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

  console.log('VNPay: checkout, xác nhận từ trang quay về, IPN gửi lại và email vé');
  const paymentTrip = await create(form('VNPAY-TEST', b2, d2, '14:00', '16:00', 'OPEN'));
  const pending = await request('booking', 'POST', '/api/v1/orders', {
    ...orderBody, tripId: paymentTrip.id, holdOwnerToken: undefined, customerEmail: 'sandbox@example.test',
  }, 201, '');
  const checkout = await request('booking', 'POST', '/api/v1/payments/vnpay', {
    pnr: pending.pnrCode, phone: orderBody.customerPhone,
  }, 201, '');
  const paymentUrl = new URL(checkout.data.paymentUrl);
  assert.equal(paymentUrl.origin + paymentUrl.pathname, 'https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html');
  assert.equal(paymentUrl.searchParams.get('vnp_Amount'), '30000000');
  assert.equal(paymentUrl.searchParams.get('vnp_OrderInfo'), `Thanh toan don ${pending.pnrCode.replace('-', '')}`);
  assert.equal(paymentUrl.searchParams.get('vnp_ReturnUrl'), 'http://localhost:3000/success');
  assert.equal(paymentUrl.searchParams.get('vnp_TxnRef'), checkout.data.reference);
  const checkoutHash = paymentUrl.searchParams.get('vnp_SecureHash');
  paymentUrl.searchParams.delete('vnp_SecureHash');
  assert.equal(checkoutHash, createHmac('sha512', vnpaySecret).update(paymentUrl.searchParams.toString()).digest('hex'));

  function signedCallback(overrides) {
    const fields = new URLSearchParams({
      vnp_TmnCode: 'TESTSHOP', vnp_TxnRef: checkout.data.reference, vnp_Amount: '30000000',
      vnp_ResponseCode: '00', vnp_TransactionStatus: '00', vnp_TransactionNo: '987654321',
      ...overrides,
    });
    fields.sort();
    fields.set('vnp_SecureHash', createHmac('sha512', vnpaySecret).update(fields.toString()).digest('hex'));
    return fields;
  }
  const signed = signedCallback();
  const tampered = new URLSearchParams(signed);
  tampered.set('vnp_Amount', '50000');
  const readStatus = async query => (await request('booking', 'GET', `/api/v1/payments/vnpay/status?${query}`, undefined, 200, '')).data;
  const sendIpn = async query => (await request('booking', 'GET', `/api/v1/payments/vnpay/ipn?${query}`, undefined, 200, '')).RspCode;
  const confirmReturn = async (query, status) => {
    const response = await fetch(`${base('booking')}/api/v1/payments/vnpay/return`, {
      method: 'POST', body: query, signal: AbortSignal.timeout(15000),
    });
    assert.equal(response.status, status, await response.text());
    checks++;
  };
  assert.equal(await readStatus(tampered), 'INVALID');
  await confirmReturn(tampered, 400);
  assert.equal(await sendIpn(tampered), '97');
  assert.equal(await sendIpn(signedCallback({ vnp_Amount: '50000' })), '04');
  assert.equal(await readStatus(signedCallback({ vnp_ResponseCode: '24', vnp_TransactionStatus: '02' })), 'FAILED');
  assert.equal(await readStatus(signed), 'PENDING');
  assert.equal((await request('booking', 'GET', `/api/v1/orders/${pending.id}`)).status, 'PENDING');
  assert.equal(await sql(`SELECT count(*) FROM ticket_emails WHERE order_id = ${pending.id}`), '0');
  await confirmReturn(signed, 204);
  await confirmReturn(signed, 204);
  assert.equal(await sendIpn(signed), '02');
  assert.equal(await readStatus(signed), 'PAID');
  assert.equal((await request('booking', 'GET', `/api/v1/orders/${pending.id}`)).status, 'PAID');
  await request('booking', 'POST', `/api/v1/orders/${pending.id}/counter-payments`, { method: 'CASH' }, 409);
  const extraPayment = signedCallback({ vnp_TransactionNo: '987654322' });
  assert.equal(await sendIpn(extraPayment), '00');
  assert.equal(await readStatus(extraPayment), 'REVIEW');
  const emailStatus = () => sql(`SELECT status FROM ticket_emails WHERE order_id = ${pending.id}`);
  if (kafkaTest) {
    for (let i = 0; i < 100 && await emailStatus() !== 'RETRY'; i++) await sleep(200);
    assert.equal(await emailStatus(), 'RETRY');
    // Advance only this fixture's retry deadline, rather than waiting a minute.
    await sql(`UPDATE ticket_emails SET next_attempt_at = now() WHERE order_id = ${pending.id}`);
  }
  for (let retries = 0; retries < 100 && await emailStatus() !== 'SENT'; retries++) await sleep(150);
  assert.equal(await emailStatus(), 'SENT');
  if (kafkaTest) {
    assert.equal(await sql(`SELECT attempts FROM ticket_emails WHERE order_id = ${pending.id} AND kafka_retry_at IS NOT NULL`), '2');
  }
  const ticketMails = deliveredMail.filter(message => message.includes('To: sandbox@example.test'));
  assert.equal(ticketMails.length, 1);
  for (const part of [pending.pnrCode, 'SGN', 'DLT', '14:00', ...orderBody.seats, '300.000 VND']) {
    assert.ok(ticketMails[0].includes(part), `Missing ticket detail in email: ${part}`);
  }

  console.log('Khôi phục không giành ghế đang giữ; hủy chuyến ngừng bán trước khi xử lý đơn');
  const closing = await create(form('CLOSING-TEST', b2, d2, '17:00', '18:00', 'OPEN'));
  const reservation = { ...orderBody, tripId: closing.id, seats: ['1A1'], holdOwnerToken: undefined };
  const previous = await request('booking', 'POST', '/api/v1/orders', reservation, 201, '');
  const ticketPath = `/api/v1/orders/${previous.id}/tickets/${previous.tickets[0].id}`;
  await request('booking', 'DELETE', ticketPath);
  const closingHold = `/api/trips/${closing.id}/holds/1A1`;
  const holdOwner = randomUUID();
  await request('trips', 'PUT', closingHold, { ownerToken: holdOwner }, 200, '');
  await request('booking', 'POST', `${ticketPath}/restore`, undefined, 409);
  await request('booking', 'POST', '/api/v1/orders', { ...reservation, seats: ['1B1'], holdOwnerToken: holdOwner, requireHold: true }, 409, '');
  const active = await request('booking', 'POST', '/api/v1/orders', { ...reservation, seats: ['1B1'] }, 201, '');
  await change(closing.id, 'CANCELLING');
  await request('trips', 'GET', `/api/public/trips/${closing.id}`, undefined, 404, '');
  await request('trips', 'PUT', closingHold, { ownerToken: randomUUID() }, 409, '');
  assert.equal(await sql(`SELECT COUNT(*) FROM trip_seat_holds WHERE trip_id = ${closing.id}`), '0');
  await request('booking', 'POST', '/api/v1/orders', reservation, 400, '');
  await request('booking', 'POST', `/api/v1/orders/${active.id}/counter-payments`, { method: 'CASH' }, 409);
  await change(closing.id, 'CANCELLED', 409);
  await request('booking', 'DELETE', `/api/v1/orders/${active.id}`, undefined, 204);
  await change(closing.id, 'CANCELLED');

  await run('node', [join(__dirname, '../employee-service/tests/dashboard-api-smoke.cjs')], {
    env: { ...env, ...databases.env('employees'), TRIP_INTERNAL_URL: base('trips'), EMPLOYEE_TEST_ADMIN_TOKEN: admin, EMPLOYEE_TEST_STAFF_TOKEN: jwt('STAFF'), EMPLOYEE_TEST_CLIENT_TOKEN: jwt('CLIENT') },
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
  if (smtp) await new Promise(done => smtp.close(done));
  if (pgStarted) await run(pg('pg_ctl'), ['-D', join(work, 'postgres'), '-m', 'fast', '-w', 'stop']);
  console.log('Stopped test services and PostgreSQL.');
});
