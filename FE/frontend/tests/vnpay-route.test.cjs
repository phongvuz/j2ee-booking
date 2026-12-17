const { test } = require("node:test");
const assert = require("node:assert/strict");
const { renderToStaticMarkup } = require("react-dom/server");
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
    else assert.match((await response.json()).message, /đường dẫn VNPay không hợp lệ/);
  }
});

test("VNPay result shows the receipt only when Booking confirms payment", async () => {
  for (const [status, heading] of [
    ["PENDING", "Đang xác nhận vé"],
    ["PAID", "Thanh toán thành công"],
    ["FAILED", "Giao dịch chưa thành công"],
    ["INVALID", "Kết quả VNPay không hợp lệ"],
    ["REVIEW", "Giao dịch cần đối soát"],
  ]) {
    const { default: SuccessPage } = load("app/(client)/success/result/page.tsx", {
      "@/lib/vnpay-server": {
        requestBookingPayment: async () => Response.json({ data: status }),
      },
    });
    const page = await SuccessPage({ searchParams: Promise.resolve({
      vnp_SecureHash: "test", vnp_ResponseCode: "00", vnp_TransactionNo: "123456", vnp_Amount: "30000000",
    }) });
    const html = renderToStaticMarkup(page);
    assert.ok(html.includes(`>${heading}</h1>`), status);
    if (status === "PAID") {
      assert.match(html, /email bạn đã cung cấp/);
      assert.match(html, /Mã giao dịch VNPay.*>123456</);
      assert.match(html, /Số tiền đã thanh toán.*>300\.000đ</);
    } else {
      assert.doesNotMatch(html, /Số tiền đã thanh toán/);
    }
    if (status === "PENDING") {
      assert.match(html, /Kiểm tra lại/);
      assert.doesNotMatch(html, /href="\/payment"/);
    }
  }
});

test("VNPay browser callback forwards signed fields to Booking before redirecting", async () => {
  const calls = [];
  const { GET } = load("app/(client)/success/route.ts", {
    "@/lib/vnpay-server": {
      requestBookingPayment: async (path, options) => {
        calls.push([path, options.method, options.body.toString()]);
        return new Response(null, { status: 204 });
      },
    },
  });
  const signedFields = "vnp_ResponseCode=00&vnp_TransactionStatus=00&vnp_OrderInfo=Dat+ve&vnp_SecureHash=test";
  const request = (query) => new Request(`http://localhost:3000/success?${query}`);
  const result = await GET(request(`${signedFields}&next=https://example.com`));
  assert.equal(result.status, 303);
  assert.equal(result.headers.get("Location"), `/success/result?${signedFields}`);
  assert.deepEqual(calls, [["/return", "POST", signedFields]]);
  const unsigned = await GET(request("vnp_ResponseCode=00&vnp_TransactionStatus=00"));
  assert.equal(unsigned.headers.get("Location"), "/success/result");
  await GET(request(signedFields.replace("ResponseCode=00", "ResponseCode=24")));
  assert.equal(calls.length, 1);
});
