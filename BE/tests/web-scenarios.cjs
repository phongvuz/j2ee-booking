const assert = require('node:assert/strict');
const { createHmac } = require('node:crypto');

async function runWebScenarios({ request, base, google, vnpaySecret, trip, adminPassword, bob }) {
  const origin = base('web');
  function browser() {
    const cookies = new Map();
    return async (path, options = {}) => {
      const url = new URL(path, origin);
      const headers = { ...options.headers };
      if (options.body) {
        headers.Origin = origin;
        headers['Content-Type'] = 'application/json';
      }
      const jar = cookies.get(url.origin) || new Map();
      if (jar.size) headers.Cookie = [...jar].map(([key, value]) => `${key}=${value}`).join('; ');
      const response = await fetch(url, { ...options, headers, redirect: 'manual',
        body: options.body ? JSON.stringify(options.body) : undefined, signal: AbortSignal.timeout(15000) });
      for (const raw of response.headers.getSetCookie()) {
        const [pair] = raw.split(';');
        const marker = pair.indexOf('=');
        if (/;\s*Max-Age=0\b/i.test(raw)) jar.delete(pair.slice(0, marker));
        else jar.set(pair.slice(0, marker), pair.slice(marker + 1));
      }
      cookies.set(url.origin, jar);
      return response;
    };
  }

  async function expect(client, path, status, options) {
    const response = await client(path, options);
    assert.equal(response.status, status, `${path}: ${response.status === status ? '' : (await response.clone().text()).slice(0, 800)}`);
    return response;
  }
  const post = (body) => ({ method: 'POST', body });
  const admin = browser(), staff = browser(), customer = browser(), guest = browser();
  const adminAuth = await expect(admin, '/api/auth/login', 200, post({ identifier: 'integration-admin', password: adminPassword, audience: 'admin' }));
  assert.equal((await adminAuth.json()).redirectTo, '/admin');
  assert.ok(adminAuth.headers.getSetCookie().every((cookie) => /HttpOnly/i.test(cookie)));
  for (const path of ['/api/trips', '/api/trips/locations', '/api/buses', '/api/employees']) await expect(admin, path, 200);
  const tripList = await expect(admin, '/api/trips?search=AUTH-TRIP', 200);
  const tripData = await tripList.json();
  assert.equal(tripData.data[0].id, trip.id);
  assert.equal(tripData.stats.total, 1);
  const dashboard = await expect(admin, '/admin', 200);
  assert.match(await dashboard.text(), /Bảng điều khiển/);

  await expect(admin, '/api/operations', 200, post({ operation: 'role', ids: [bob], fields: { role: 'STAFF' } }));
  const staffLogin = await expect(staff, '/api/auth/login', 200, post({ identifier: 'bob', password: 'Correct-password-123', audience: 'admin' }));
  assert.equal((await staffLogin.json()).redirectTo, '/admin/orders');
  await expect(staff, '/admin/orders', 200);
  await expect(staff, '/api/buses', 403);
  await expect(staff, '/api/operations', 403, post({ operation: 'role', ids: [bob], fields: { role: 'CLIENT' } }));

  google.setProfile({ sub: 'web-google-user', email: 'web-customer@example.test', name: 'Google Web Customer' });
  let url = origin + '/api/auth/google/start?next=/profile';
  for (let i = 0; i < 6 && url !== origin + '/profile'; i++) {
    const response = await customer(url);
    const redirect = response.headers.get('location');
    assert.ok(redirect, `missing OAuth redirect for ${new URL(url).pathname}: ${response.status}`);
    url = new URL(redirect, url).href;
    assert.doesNotMatch(url, /accessToken|refreshToken|codeVerifier/);
  }
  assert.equal(url, origin + '/profile');
  assert.match(await (await expect(customer, '/profile', 200)).text(), /Google Web Customer/);
  await expect(customer, '/api/buses', 403);
  assert.match(await (await expect(customer, '/trips?from=SGN', 200)).text(), /Đà Lạt/);
  await expect(customer, `/trips/${trip.id}`, 200);

  const selection = `/api/trips/${trip.id}/selection`;
  const seat = '1A2';
  await expect(customer, selection, 200, post({ seat, selected: true }));
  const own = await (await expect(customer, selection, 200)).json();
  assert.deepEqual(own.data.find((item) => item.seat === seat), { seat, mine: true, booked: false });
  await expect(guest, selection, 409, post({ seat, selected: true }));

  const contact = { phone: '0908888777', email: 'web-customer@example.test' };
  const created = await (await expect(customer, '/api/bookings', 201, post({
    tripId: trip.id, seats: [seat], fullName: 'Google Web Customer', ...contact,
  }))).json();
  const pnr = created.data.pnr;
  const history = await expect(customer, '/bookings', 200);
  assert.ok((await history.text()).includes(pnr));
  const lookupPath = `/api/bookings?pnr=${pnr}&phone=${contact.phone}`;
  const lookup = await (await expect(guest, lookupPath, 200)).json();
  assert.equal(lookup.data[0].pnr, pnr);

  const checkout = await (await expect(customer, '/api/payments/vnpay', 201, post({ pnr, ...contact }))).json();
  const redirect = new URL(checkout.data.paymentUrl);
  assert.equal(redirect.protocol, 'https:');
  const callback = (transaction) => {
    const fields = new URLSearchParams({ vnp_TmnCode: 'TESTSHOP', vnp_TxnRef: redirect.searchParams.get('vnp_TxnRef'),
      vnp_Amount: redirect.searchParams.get('vnp_Amount'), vnp_ResponseCode: '00', vnp_TransactionStatus: '00', vnp_TransactionNo: transaction });
    fields.sort();
    fields.set('vnp_SecureHash', createHmac('sha512', vnpaySecret).update(fields.toString()).digest('hex'));
    return fields;
  };
  const paid = callback('123451');
  const returned = await expect(customer, '/success?' + paid, 303);
  const resultPath = returned.headers.get('location');
  assert.match(resultPath, /^\/success\/result\?/);
  assert.match(await (await expect(customer, resultPath, 200)).text(), /Vé của bạn đã được xác nhận/);
  const confirmed = await (await expect(guest, lookupPath, 200)).json();
  assert.equal(confirmed.data[0].status, 'CONFIRMED');
  const paidOrder = await (await expect(staff, `/admin/orders?pnr=${pnr}`, 200)).text();
  assert.match(paidOrder, /Đã thanh toán/);
  assert.doesNotMatch(paidOrder, /Xác nhận đã thu/);
  assert.equal((await request('booking', 'GET', '/api/v1/payments/vnpay/ipn?' + paid, undefined, 200, '')).RspCode, '02');
  const duplicate = callback('123452');
  assert.equal((await request('booking', 'GET', '/api/v1/payments/vnpay/ipn?' + duplicate, undefined, 200, '')).RspCode, '00');
  assert.match(await (await expect(staff, '/admin/payments?status=REVIEW', 200)).text(), /VNP-123452/);
  const refund = { operation: 'refund-review', ids: ['VNP-123452'], fields: { reference: 'REFUND-123452', confirmed: 'on' } };
  await expect(customer, '/api/operations', 403, post(refund));
  await expect(staff, '/api/operations', 200, post(refund));
  await expect(staff, '/api/operations', 200, post(refund));
  assert.match(await (await expect(customer, '/success/result?' + duplicate, 200)).text(), /Giao dịch đã được hoàn tiền/);

  await expect(customer, '/api/auth/logout', 200, { method: 'POST' });
  await expect(customer, '/profile', 307);
  console.log('PASS: Next.js login Google, ba vai trò, giữ ghế, đặt vé, tra cứu, thanh toán và đối soát qua HTTP');
}

module.exports = { runWebScenarios };
