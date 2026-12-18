const { test } = require("node:test");
const assert = require("node:assert/strict");
const { load } = require("./load-ts.cjs");

test("admin operations report Vietnamese errors for invalid input and preserve business conflicts", async ({ mock }) => {
  const { POST } = load("app/api/operations/route.ts", {
    "@/lib/session": { apiSession: async () => ({ token: "test" }) },
  });
  const conflict = "Đơn vé này đã bị hủy.";
  const fetch = mock.method(globalThis, "fetch", async () => Response.json({ detail: conflict }, { status: 409 }));
  const submit = (operation, fields) => POST(new Request("http://localhost:3000/api/operations", {
    method: "POST", body: JSON.stringify({ operation, ids: [1], fields }),
  }));
  for (const [operation, fields, message] of [
    ["counter-create", { tripId: "0" }, "ID chuyến phải là số nguyên dương"],
    ["update-order", { customerName: "Khách thử", customerPhone: "abc" }, "Số điện thoại phải bắt đầu"],
    ["role", { role: "ADMIN" }, "Vui lòng chọn quyền Khách hàng hoặc Nhân viên bán vé."],
    ["account-status", { status: "UNKNOWN" }, "Trạng thái tài khoản không hợp lệ."],
    ["refund-review", {}, "Cần xác nhận tiền đã hoàn."],
  ]) {
    const response = await submit(operation, fields);
    assert.equal(response.status, 400);
    assert.ok((await response.json()).message.startsWith(message));
  }
  assert.equal(fetch.mock.callCount(), 0);
  const response = await submit("update-order", { customerName: "Khách thử", customerPhone: "0900000000" });
  assert.equal(response.status, 409);
  assert.equal((await response.json()).message, conflict);
});

test("only same-origin admin operations forward account status changes to AuthService", async ({ mock }) => {
  const apiClient = load("lib/api-client.ts");
  let role = "STAFF";
  const { POST } = load("app/api/operations/route.ts", {
    "@/lib/api-client": apiClient,
    "@/lib/session": { apiSession: async (roles) => {
      if (!roles.includes(role)) throw new apiClient.ApiError("Cần quyền ADMIN.", 403);
      return { token: "admin-test" };
    } },
  });
  const changes = [];
  mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(url.pathname, "/api/admin/users/4/status");
    assert.equal(options.method, "PATCH");
    assert.equal(options.headers.get("authorization"), "Bearer admin-test");
    changes.push(JSON.parse(options.body).status);
    return Response.json({ id: 4 });
  });
  const submit = (status, headers) => POST(new Request("http://localhost:3000/api/operations", {
    method: "POST", headers, body: JSON.stringify({ operation: "account-status", ids: [4], fields: { status } }),
  }));
  assert.equal((await submit("BLOCKED")).status, 403);
  role = "ADMIN";
  assert.equal((await submit("BLOCKED", { origin: "http://other.test" })).status, 403);
  assert.equal((await submit("BLOCKED")).status, 200);
  assert.equal((await submit("ACTIVE")).status, 200);
  assert.deepEqual(changes, ["BLOCKED", "ACTIVE"]);
});

test("counter sales use existing trip IDs and the same seat codes as online sales", async ({ mock }) => {
  const { default: generateSeats, bookingSeatCode } = load("components/trips/seatUtils.ts");
  const tripId = 73;
  const seats = generateSeats([], 22);
  const codes = ["A01", "A05"].map((id) => bookingSeatCode(seats.find((seat) => seat.id === id)));
  assert.deepEqual(codes, ["1A1", "2A5"]);

  const apiClient = load("lib/api-client.ts");
  let role = "CLIENT";
  const mocks = { "@/lib/api-client": apiClient, "@/lib/session": { apiSession: async (roles) => {
    if (!roles.includes(role)) throw new apiClient.ApiError("Không có quyền bán vé.", 403);
    return { token: "staff-test" };
  } } };
  const { GET } = load("app/api/trips/bookable/route.ts", mocks);
  const { POST } = load("app/api/operations/route.ts", mocks);
  const fetch = mock.method(globalThis, "fetch", async (url, options) => {
    if (url.pathname === "/api/public/trips") {
      assert.equal(url.searchParams.get("page"), "1");
      return Response.json({ content: [{ tripId }], page: 1, size: 30, totalElements: 31, totalPages: 2 });
    }
    assert.equal(url.pathname, "/api/v1/orders/counter");
    assert.equal(options.headers.get("authorization"), "Bearer staff-test");
    assert.deepEqual(JSON.parse(options.body).order.seats, codes);
    assert.equal(JSON.parse(options.body).order.tripId, tripId);
    return Response.json({ data: { id: 1 } }, { status: 201 });
  });
  const page = new Request("http://localhost:3000/api/trips/bookable?page=2");
  assert.equal((await GET(page)).status, 403);
  assert.equal(fetch.mock.callCount(), 0);
  role = "STAFF";
  assert.equal((await (await GET(page)).json()).data.content[0].tripId, tripId);
  const response = await POST(new Request("http://localhost:3000/api/operations", {
    method: "POST", body: JSON.stringify({ operation: "counter-create", fields: {
      tripId: String(tripId), seats: codes.join(","), customerName: "Khách thử", customerPhone: "0900000000",
    } }),
  }));
  assert.equal(response.status, 200);
  assert.equal(fetch.mock.callCount(), 2);
});
