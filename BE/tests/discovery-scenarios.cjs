const assert = require('node:assert/strict');
const sleep = ms => new Promise(done => setTimeout(done, ms));
const expected = { 'AUTH-SERVICE': 'auth', 'TRIP-SERVICE': 'trips',
  'BOOKING-SERVICE': 'booking', 'EMPLOYEE-SERVICE': 'employees' };

async function registry(base) {
  const response = await fetch(base('eureka') + '/eureka/apps', {
    headers: { Accept: 'application/json' }, signal: AbortSignal.timeout(3000),
  });
  assert.equal(response.status, 200);
  return (await response.json()).applications.application || [];
}

async function eventually(description, check) {
  for (let attempt = 0; attempt < 90; attempt++) {
    if (await check()) return;
    await sleep(1000);
  }
  throw new Error('Timed out: ' + description);
}

async function waitForDiscovery({ base, admin }) {
  console.log('Eureka: wait for four healthy registrations and Dashboard discovery');
  await eventually('four services registered UP', async () => {
    const apps = await registry(base);
    return Object.entries(expected).every(([name, service]) => {
      const instances = apps.find(app => app.name === name)?.instance || [];
      return instances.some(instance => instance.status === 'UP'
        && instance.hostName === '127.0.0.1' && Number(instance.port.$) === Number(new URL(base(service)).port));
    });
  });
  await eventually('Dashboard calls Booking/Trip through Eureka', async () => {
    const response = await fetch(base('employees') + '/dashboard/stats', {
      headers: { Authorization: 'Bearer ' + admin }, signal: AbortSignal.timeout(15000),
    });
    return response.status === 200;
  });
}

async function runDiscoveryScenarios({ request, base }) {
  console.log('Eureka: registry, health, JWT forwarding and missing service returns 503');
  const apps = await registry(base);
  assert.deepEqual(apps.map(app => app.name).sort(), Object.keys(expected).sort());
  for (const service of ['eureka', 'auth', 'trips', 'booking', 'employees']) {
    assert.equal((await request(service, 'GET', '/actuator/health', undefined, 200, '')).status, 'UP');
  }
  const stats = await request('employees', 'GET', '/dashboard/stats');
  assert.equal(typeof stats.activeBuses, 'number');
  await request('employees', 'GET', '/dashboard/stats', undefined, 401, '');

  // Loại Trip khỏi các instance UP để chứng minh Dashboard không dùng URL cứng.
  const trip = apps.find(app => app.name === 'TRIP-SERVICE').instance[0];
  const response = await fetch(base('eureka') + '/eureka/apps/TRIP-SERVICE/'
    + encodeURIComponent(trip.instanceId) + '/status?value=OUT_OF_SERVICE', {
    method: 'PUT', signal: AbortSignal.timeout(3000),
  });
  assert.equal(response.status, 200);
  await eventually('Dashboard returns 503 without an UP Trip instance', async () => {
    // request helper also checks that a failed source never becomes zero statistics.
    try {
      await request('employees', 'GET', '/dashboard/stats', undefined, 503);
      return true;
    } catch (failure) {
      if (failure.code !== 'ERR_ASSERTION') throw failure;
      return false;
    }
  });
}

module.exports = { waitForDiscovery, runDiscoveryScenarios };
