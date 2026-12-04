const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');

const owners = {
  auth: ['auth_test', ['users', 'user_identities', 'auth_codes', 'auth_refresh_tokens']],
  booking: ['booking_test', ['orders', 'order_seats', 'trip_snapshots', 'trip_seat_holds', 'payment_receipts',
    'ticket_cancellations', 'ticket_emails', 'vnpay_attempts']],
  trips: ['trip_test', ['buses', 'trips', 'booking_trip_guards']],
  employees: ['employee_test', ['employees', 'driver_guards']],
};

async function testDatabases(psql, port) {
  function sql(database, statement) {
    return new Promise((resolve, reject) => {
      const child = spawn(psql, ['-h', '127.0.0.1', '-p', String(port), '-U', 'booking',
        '-d', database, '-v', 'ON_ERROR_STOP=1', '-At', '-q', '-f', '-'], {
        windowsHide: true, env: { ...process.env, PGCLIENTENCODING: 'UTF8' },
      });
      let output = '';
      child.stdout.on('data', chunk => output += chunk);
      child.stderr.on('data', chunk => process.stderr.write(chunk));
      child.once('error', reject);
      child.once('close', code => code === 0 ? resolve(output.trim()) : reject(new Error('SQL fixture failed: ' + database)));
      child.stdin.end(Buffer.from(statement, 'utf8'));
    });
  }

  for (const [database] of Object.values(owners)) {
    await sql('postgres', `
      CREATE ROLE ${database}_app LOGIN;
      CREATE DATABASE ${database} OWNER ${database}_app;
      REVOKE CONNECT ON DATABASE ${database} FROM PUBLIC;
    `);
  }

  return {
    sql: (service, statement) => sql(owners[service][0], statement),
    env(service) {
      if (!owners[service]) return {};
      const [database] = owners[service];
      const url = `jdbc:postgresql://127.0.0.1:${port}/${database}`;
      return { DB_URL: url, SPRING_DATASOURCE_URL: url, DB_USERNAME: database + '_app',
        DB_USERNAME_LOCAL: database + '_app', DB_PASSWORD: '', DB_PASSWORD_LOCAL: '' };
    },
    async verify() {
      for (const [database, tables] of Object.values(owners)) {
        const actual = await sql(database, "SELECT tablename FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename");
        assert.deepEqual(actual.split(/\r?\n/), [...tables, 'flyway_schema_history'].sort());
        for (const [other] of Object.values(owners)) {
          const access = await sql(database, `SELECT has_database_privilege('${other}_app', '${database}', 'CONNECT')`);
          assert.equal(access, other === database ? 't' : 'f');
        }
      }
    },
  };
}

module.exports = { testDatabases };
