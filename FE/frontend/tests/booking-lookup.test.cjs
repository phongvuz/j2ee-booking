const { test } = require("node:test");
const assert = require("node:assert/strict");
const { NextRequest } = require("next/server");
const { renderToStaticMarkup } = require("react-dom/server");
const { load } = require("./load-ts.cjs");

test("lookup uses only the booking code and renders the itinerary without exposing guest contact details", async ({ mock }) => {
  const pnr = "SGU-TEST123";
  const publicDetails = {
    seats: ["1A1"],
    tripId: 4, tripCode: "SGN-DLT-4", departure: "SGN", destination: "DLT", departureDate: "2026-12-25", departureTime: "07:00:00",
    bookingDate: "2026-12-18T10:30:00", totalPrice: 300000, refundDue: 0,
    tickets: [{ seatCode: "1A1", status: "PAID", unitPrice: 300000, paymentMethod: "VNPAY" }],
  };
  mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(url.pathname, "/api/v1/orders/search");
    assert.equal(url.search, `?pnr=${pnr}`);
    assert.equal(options.headers.get("X-Booking-Phone"), null);
    return Response.json({ pnrCode: pnr, status: "PAID", details: null, publicDetails });
  });
  const { GET } = load("app/api/bookings/route.ts", { "@/lib/session": { currentSession: async () => null } });
  const url = `http://localhost:3000/api/bookings?pnr=${pnr}`;
  const response = await GET(new NextRequest(url));
  assert.equal(response.headers.get("Cache-Control"), "no-store");
  const { data } = await response.json();
  assert.equal(data[0].user, null);
  const states = [pnr, data, false, ""];
  const { default: Lookup } = load("app/(client)/lookup/page.tsx", {
    react: { ...require("react"), useState: () => [states.shift()] },
  });
  const html = renderToStaticMarkup(Lookup());
  assert.doesNotMatch(html, /name="phone"|Họ tên khách hàng|Số điện thoại đặt vé/);
  for (const label of ["Hồ Chí Minh", "Đà Lạt", "07:00", "SGN-DLT-4", "Ghế 1A1", "VNPay", "300.000đ"]) {
    assert.ok(html.includes(label), label);
  }
});
