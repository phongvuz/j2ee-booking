const { test } = require("node:test");
const assert = require("node:assert/strict");
const { load } = require("./load-ts.cjs");

test("checkout accepts both VNPay Sandbox hosts and rejects other payment URLs", async () => {
  for (const [paymentUrl, status] of [
    ["https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html?vnp_TxnRef=test", 201],
    ["https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?vnp_TxnRef=test", 201],
    ["https://pay.vnpay.vn/paymentv2/vpcpay.html", 502],
    ["http://sandbox.vnpaytest.vn/paymentv2/vpcpay.html", 502],
    ["https://sandbox.vnpaytest.vn/other", 502],
    ["https://user@sandbox.vnpaytest.vn/paymentv2/vpcpay.html", 502],
  ]) {
    const { POST } = load("app/api/payments/vnpay/route.ts", {
      "@/lib/vnpay-server": {
        requestBookingPayment: async () => Response.json({ data: { paymentUrl } }, { status: 201 }),
      },
    });
    const response = await POST(new Request("http://localhost:3000/api/payments/vnpay", {
      method: "POST",
      body: JSON.stringify({ pnr: "NHAXE-TEST", phone: "0900000000" }),
    }));
    assert.equal(response.status, status, paymentUrl);
    if (status === 201) assert.equal((await response.json()).data.paymentUrl, paymentUrl);
  }
});
