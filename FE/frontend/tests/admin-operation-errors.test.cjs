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
