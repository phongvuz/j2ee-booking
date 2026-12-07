const assert = require('node:assert/strict');

// Chạy từ gốc repo: node --env-file=BE/.env BE/db/seed-demo.cjs
const samples = [
  ['An', 'Minh', 'SGN', 'DLT', '07:00', '13:30', 300000, 'CASH'],
  ['Bình', 'Phúc', 'DLT', 'SGN', '08:00', '15:00', 320000, 'BANK_TRANSFER'],
  ['Chi', 'Toàn', 'SGN', 'NHA', '09:00', '17:00', 350000, 'REFUNDED'],
  ['Dũng', 'Hải', 'NHA', 'SGN', '10:00', '18:00', 340000, 'CANCELLED'],
  ['Giang', 'Sơn', 'HAN', 'DAD', '06:00', '20:00', 460000, 'PENDING'],
];
const vietnamDate = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' });

async function request(port, path, { token, method = 'GET', body } = {}) {
  assert.ok(Number.isInteger(port) && port > 0 && port <= 65535, 'Cổng backend không hợp lệ.');
  const response = await fetch(`http://127.0.0.1:${port}${path}`, {
    method, redirect: 'error', signal: AbortSignal.timeout(15000),
    headers: { ...(token && { Authorization: `Bearer ${token}` }), ...(body && { 'Content-Type': 'application/json' }) },
    body: body && JSON.stringify(body),
  });
  const result = response.status === 204 ? null : await response.json();
  if (!response.ok) {
    throw Object.assign(new Error(`${method} ${path} (${response.status}): ${result?.message ?? result?.detail ?? 'Yêu cầu thất bại'}`),
      { status: response.status });
  }
  return result;
}

async function seed() {
  const { AUTH_ADMIN_USERNAME, AUTH_ADMIN_PASSWORD, DEMO_PASSWORD = 'NomadMau2026!' } = process.env;
  assert.ok(AUTH_ADMIN_USERNAME && AUTH_ADMIN_PASSWORD, 'Cần AUTH_ADMIN_USERNAME và AUTH_ADMIN_PASSWORD của admin cục bộ.');
  const auth = Number(process.env.AUTH_PORT || 8090);
  const tripPort = Number(process.env.TRIP_PORT || 8080);
  const employee = Number(process.env.EMPLOYEE_PORT || 8082);
  const booking = Number(process.env.BOOKING_PORT || 8081);
  const login = (username, password) => request(auth, '/api/auth/login', { method: 'POST', body: { username, password } });
  const admin = await login(AUTH_ADMIN_USERNAME, AUTH_ADMIN_PASSWORD);
  assert.equal(admin.user.role, 'ADMIN');
  const token = admin.accessToken;
  const orders = '/api/v1/orders';
  const rows = [];

  for (const [index, [name, driverName, departure, destination, start, end, price, outcome]] of samples.entries()) {
    const suffix = String(index + 1).padStart(2, '0');
    const username = `nomad-mau-${suffix}`;
    const email = `${username}@example.test`;
    const fullName = `Khách Mẫu ${name}`;
    const phone = `09070000${suffix}`;
    let client;
    try {
      client = await request(auth, '/api/auth/register', { method: 'POST', body: { username, email, fullName, password: DEMO_PASSWORD } });
    } catch (error) {
      if (error.status !== 409) throw error;
      client = await login(username, DEMO_PASSWORD);
    }
    assert.equal(client.user.email, email);
    assert.equal(client.user.role, 'CLIENT');

    const msnv = `MAU-TX-${suffix}`;
    const drivers = await request(employee, `/employees/search?search=${msnv}`, { token });
    const driver = drivers.content.find((item) => item.msnv === msnv) ?? (await request(employee, '/employees', {
      token, method: 'POST', body: { msnv, name: `Tài Xế Mẫu ${driverName}`, role: 'Driver', phone: `09080000${suffix}` },
    })).data;

    const busCode = `MAU-XE-${suffix}`;
    const buses = await request(tripPort, `/api/buses?search=${busCode}`, { token });
    const bus = buses.content.find((item) => item.busCode === busCode) ?? await request(tripPort, '/api/buses', {
      token, method: 'POST', body: { busCode, plateNumber: `51B-970.${suffix}`, type: 'Limousine 22 phòng', seatCount: 22, status: 'ACTIVE' },
    });

    const tripCode = `MAU-CH-${suffix}`;
    const trips = await request(tripPort, `/api/trips?keyword=${tripCode}`, { token });
    const departureDate = vietnamDate.format(new Date(Date.now() + (index + 2) * 86400000));
    const trip = trips.content.find((item) => item.tripCode === tripCode) ?? await request(tripPort, '/api/trips', {
      token, method: 'POST', body: { tripCode, driverId: driver.id, busId: bus.id, departure, destination, price,
        departureDate, departureTime: start, endsAt: `${departureDate}T${end}:00+07:00`, status: 'OPEN' },
    });

    const customer = { token: client.accessToken };
    const history = await request(booking, `${orders}/mine`, customer);
    let order = history.content.find((item) => item.tripId === trip.id && item.customerPhone === phone) ?? await request(booking, orders, {
      ...customer, method: 'POST', body: { tripId: trip.id, customerName: fullName, customerPhone: phone, seats: ['1A1'] },
    });
    assert.equal(order.userId, client.user.id);
    const orderPath = `${orders}/${order.id}`;
    if (order.status === 'PENDING' && ['CASH', 'BANK_TRANSFER', 'REFUNDED'].includes(outcome)) {
      order = (await request(booking, `${orderPath}/counter-payments`, {
        token, method: 'POST', body: { method: outcome === 'BANK_TRANSFER' ? outcome : 'CASH' },
      })).data;
    }
    if ((outcome === 'REFUNDED' && order.status === 'PAID') || (outcome === 'CANCELLED' && order.status === 'PENDING')) {
      await request(booking, orderPath, { token, method: 'DELETE' });
      order = await request(booking, orderPath, { token });
    }
    if (outcome === 'REFUNDED') {
      const ticket = order.tickets.find((item) => item.seatCode === '1A1');
      const cancellation = ticket?.cancellations.find((item) => item.refundDue);
      if (cancellation) {
        order = (await request(booking, `${orderPath}/tickets/${ticket.id}/refunds/${cancellation.id}`, {
          token, method: 'PUT', body: { method: 'CASH', actuallyRefunded: true },
        })).data;
      }
    }
    const refunded = order.tickets.some((ticket) => ticket.cancellations.some((item) => item.refundedAt));
    rows.push({ user: username, driver: msnv, bus: busCode, trip: tripCode, pnr: order.pnrCode, phone,
      status: refunded ? 'REFUNDED' : order.status,
    });
  }
  console.table(rows);
}

seed().catch((error) => {
  console.error(error.message, error.cause?.message ?? '');
  process.exitCode = 1;
});
