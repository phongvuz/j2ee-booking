const { test } = require("node:test");
const assert = require("node:assert/strict");
const { load } = require("./load-ts.cjs");
process.env.SESSION_SECRET = "trip-id-seat-secret-".repeat(3);
test("trip IDs require numeric positive database integers; URLs parse decimal digits", () => {
  const { tripIdSchema, parseTripId } = load("lib/trip-id.ts");
  for (const id of [1, 42, 2147483647]) assert.equal(tripIdSchema.parse(id), id);
  for (const id of ["42", "SG-DL-01", true, null, undefined, 0, -1, 1.5, NaN, Infinity, 2147483648]) {
    assert.equal(tripIdSchema.safeParse(id).success, false);
  }
  assert.equal(parseTripId("42"), 42);
  assert.equal(parseTripId("0042"), 42);
  for (const id of ["", "SG-DL-01", "0", "-1", "1.5", "1e2", "0x2a", "+42", " 42", "2147483648"]) {
    assert.throws(() => parseTripId(id), { status: 400 });
  }
});

test("online and offline bookings reject string IDs and trip forms have no code field", () => {
  const { onlineOrderSchema, offlineOrderSchema } = load("lib/validations/order.ts");
  const input = { tripId: 42, seats: ["A01"], fullName: "Khách hàng", phone: "0901234567" };
  for (const schema of [onlineOrderSchema, offlineOrderSchema]) {
    assert.equal(schema.parse(input).tripId, 42);
    for (const tripId of ["42", "SG-DL-01", true, 0, -1, 1.5, 2147483648]) {
      assert.equal(schema.safeParse({ ...input, tripId }).success, false);
    }
  }
  const { tripSchema } = load("lib/validations/trip.ts");
  const trip = tripSchema.parse({ code: "OLD-CODE", from: "Sài Gòn", to: "Đà Lạt", time: "2026-12-02T08:00", price: 300000, busId: "BUS-001" });
  assert.equal("code" in trip, false);
});
