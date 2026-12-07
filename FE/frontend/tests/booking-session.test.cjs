const { test } = require("node:test");
const assert = require("node:assert/strict");
const { NextRequest } = require("next/server");
const { load } = require("./load-ts.cjs");

test("checkout renews the session and requires an explicit guest choice when renewal is rejected", async (t) => {
  for (const [label, refreshStatus, orderStatus, asGuest, expectedStatus, role = "CLIENT"] of [
    ["renewed customer", 200, 201, false, 201],
    ["seat expired after renewal", 200, 409, false, 409],
    ["expired session", 401, null, false, 401],
    ["explicit guest checkout", null, 201, true, 201],
    ["auth unavailable", 503, null, false, 503],
    ["renewed staff", 200, null, false, 403, "STAFF"],
  ]) {
    await t.test(label, async ({ mock }) => {
      const request = new NextRequest("http://localhost:3000/api/bookings", {
        method: "POST",
        headers: { cookie: "nomad_hold_2=test-hold; nomad_refresh=old-refresh" },
        body: JSON.stringify({ tripId: 2, seats: ["1B5"], fullName: "Khách thử", phone: "0900000000", email: "test@example.com", asGuest }),
      });
      const { POST } = load("app/api/bookings/route.ts", {
        "next/headers": { cookies: async () => request.cookies },
      });
      const calls = [];
      mock.method(globalThis, "fetch", async (url, options) => {
        const body = JSON.parse(options.body);
        calls.push([url.pathname, options.headers.get("Authorization"), body]);
        if (url.pathname === "/api/auth/refresh") {
          return Response.json({ accessToken: "renewed-access", refreshToken: "renewed-refresh", expiresIn: 900,
            user: { role } }, { status: refreshStatus });
        }
        return Response.json({ pnrCode: "TEST-PNR" }, { status: orderStatus });
      });

      const response = await POST(request);
      assert.equal(response.status, expectedStatus);
      if (refreshStatus !== null) assert.deepEqual(calls.shift(), ["/api/auth/refresh", null, { refreshToken: "old-refresh" }]);
      if (orderStatus !== null) {
        assert.deepEqual(calls.shift(), ["/api/v1/orders", asGuest ? null : "Bearer renewed-access", {
          tripId: 2, seats: ["1B5"], holdOwnerToken: "test-hold", requireHold: true,
          customerName: "Khách thử", customerPhone: "0900000000", customerEmail: "test@example.com",
        }]);
      }
      assert.deepEqual(calls, []);
      const cookies = response.headers.get("Set-Cookie") ?? "";
      if (refreshStatus === 200) {
        assert.match(cookies, /nomad_access=renewed-access/);
        assert.match(cookies, /nomad_refresh=renewed-refresh/);
      } else {
        assert.equal(cookies, "");
      }
      if (expectedStatus === 401) assert.deepEqual((await response.json()).errors, ["BOOKING_SESSION_EXPIRED"]);
    });
  }
});
