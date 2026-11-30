const { test } = require("node:test");
const assert = require("node:assert/strict");
const { load } = require("./load-ts.cjs");

const reference = "NHAXE-42-1234567890ABCDEF";
const phone = "0901234567";

function setup() {
  const reads = [];
  const records = [
    { id: 1, pnr: reference, passengerPhone: "+84901234567", passengerName: "Passenger", seatNumber: "A01" },
    { id: 2, pnr: "NHAXE-43-FEDCBA0987654321", passengerPhone: phone, passengerName: "Passenger", seatNumber: "A02" },
    { id: 3, pnr: "NHAXE-44-1234567890ABCDEF", passengerPhone: "0901234568", passengerName: "Other passenger", seatNumber: "B01" },
  ];
  const prisma = { booking: { findMany: async (args) => {
    reads.push(args);
    assert.equal(args.where.OR, undefined);
    return records.filter((record) => record.pnr === args.where.pnr && args.where.passengerPhone.in.includes(record.passengerPhone));
  } } };
  const cache = new Map();
  const mocks = {
    "@/lib/prisma": { prisma },
    "@/lib/booking-access": { grantBookingAccess() {} },
  };
  const service = load("services/bookingService.ts", mocks, cache);
  const route = load("app/api/bookings/route.ts", mocks, cache);
  return { service, get: (query) => route.GET(new Request(`http://localhost/api/bookings?${query}`)), reads };
}

test("lookup rejects phone-only and PNR-only requests without querying bookings", async () => {
  const s = setup();
  for (const filter of [{}, { phone }, { pnr: reference }, { query: phone }, { query: reference }, { pnr: reference, phone: "bad" }]) {
    await assert.rejects(s.service.getBookings(filter), { status: 400 });
  }
  assert.equal(s.reads.length, 0);
});

test("lookup requires the exact PNR and passenger phone pair and returns only that group", async () => {
  const { service } = setup();
  const result = await service.getBookings({ pnr: ` ${reference} `, phone: ` ${phone} ` });
  assert.deepEqual(result.map((record) => record.id), [1]);
  assert.deepEqual(result[0].user, { fullName: "Passenger", phone: "+84901234567" });
  assert.deepEqual((await service.getBookings({ pnr: reference, phone: "+84901234567" })).map(({ id }) => id), [1]);
  assert.deepEqual(await service.getBookings({ pnr: reference, phone: "0901234568" }), []);
  assert.deepEqual(await service.getBookings({ pnr: "wrong-reference", phone }), []);
});

test("public API rejects the old phone enumeration interface and does not cache results or errors", async () => {
  const s = setup();
  for (const query of [`phone=${phone}`, `query=${phone}`, `query=${reference}`, `pnr=${reference}`]) {
    const response = await s.get(query);
    assert.equal(response.status, 400);
    assert.equal(response.headers.get("cache-control"), "no-store");
  }
  assert.equal(s.reads.length, 0);
  const response = await s.get(new URLSearchParams({ pnr: reference, phone }));
  assert.equal(response.status, 200);
  assert.equal(response.headers.get("cache-control"), "no-store");
  const body = await response.json();
  assert.equal(body.count, 1);
  assert.deepEqual(body.data.map((record) => record.id), [1]);
  const wrongPhone = await s.get(new URLSearchParams({ pnr: reference, phone: "0901234568" }));
  const wrongPnr = await s.get(new URLSearchParams({ pnr: "WRONG-PNR", phone }));
  assert.equal(wrongPhone.status, 404);
  assert.equal(wrongPnr.status, 404);
  const error = await wrongPhone.json();
  assert.deepEqual(error, await wrongPnr.json());
  const malformedPhone = await s.get(new URLSearchParams({ pnr: reference, phone: "bad" }));
  assert.equal(malformedPhone.status, 404);
  assert.deepEqual(error, await malformedPhone.json());
});

test("payment status requires the booking owner or a signed cookie for the same PNR", async () => {
  process.env.SESSION_SECRET = "test-only-booking-access-secret-123456789";
  const { NextResponse } = require("next/server");
  const browserCookies = new Map();
  let ownerId;
  let reads = 0;
  const { bookingAccessSignature, sessionCookieOptions, SESSION_AGE } = load("lib/session.ts", {
    "@/lib/prisma": { prisma: {} },
  });
  const mocks = {
    "next/headers": { cookies: async () => browserCookies },
    "@/lib/session": {
      bookingAccessSignature, sessionCookieOptions, SESSION_AGE,
      getCurrentCustomer: async () => ownerId ? { userId: ownerId } : null,
    },
    "@/lib/prisma": { prisma: { booking: { findFirst: async ({ where }) =>
      where.pnr === reference && where.userId === 7 ? { id: 1 } : null } } },
    "@/services/paymentService": { getPaymentStatus: async () => { reads++; return { status: "NONE" }; } },
  };
  const cache = new Map();
  const { grantBookingAccess } = load("lib/booking-access.ts", mocks, cache);
  const { GET } = load("app/api/payments/status/route.ts", mocks, cache);
  const get = (pnr = reference) => GET(new Request("http://localhost/api/payments/status?pnr=" + pnr));
  assert.equal((await get()).status, 404);
  ownerId = 99;
  assert.equal((await get()).status, 404);
  assert.equal(reads, 0);
  ownerId = 7;
  assert.equal((await get()).status, 200);

  ownerId = undefined;
  const response = NextResponse.json({});
  grantBookingAccess(response, reference);
  const proof = response.cookies.getAll()[0];
  assert.equal(proof.httpOnly, true);
  browserCookies.set(proof.name, { value: proof.value.slice(0, -1) + (proof.value.endsWith("0") ? "1" : "0") });
  assert.equal((await get()).status, 404);
  browserCookies.set(proof.name, proof);
  assert.equal((await get()).status, 200);
  assert.equal((await get("DIFFERENT-PNR")).status, 404);
  assert.equal(reads, 2);
});
