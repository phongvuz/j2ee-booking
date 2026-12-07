const { test } = require("node:test");
const assert = require("node:assert/strict");
const { load } = require("./load-ts.cjs");

test("trip form times reach TripService in Vietnam local time on create and edit", async () => {
  const writes = [];
  const { manageTrips } = load("lib/admin-adapter.ts", {
    "@/lib/spring": {
      spring: async (_service, path, options) => {
        if (options.method) writes.push(JSON.parse(options.body));
        else if (path === "/api/trips/42") return { tripCode: "TRIP-42" };
      },
    },
  });
  const { tripSchema } = load("lib/validations/trip.ts");
  const fields = { from: "SGN", to: "DLT", price: 300000, busId: "1", endsAt: "2026-12-02T12:00:30" };
  const submit = (method, time) => {
    const path = method === "PUT" ? ["42"] : [];
    const request = new Request("http://localhost/api/trips", { method, body: JSON.stringify(tripSchema.parse({ ...fields, time })) });
    return manageTrips(request, new URLSearchParams(), path, "test");
  };

  await submit("POST", "2026-12-02T08:00");
  await submit("POST", "2026-12-02T08:15:30");
  await submit("PUT", "2026-12-01T17:00:30.123456Z");
  await submit("PUT", "2026-12-02T08:00+07:00");
  assert.deepEqual(writes.map(({ departureDate, departureTime, endsAt }) => [departureDate, departureTime, endsAt]), [
    ["2026-12-02", "08:00:00", "2026-12-02T05:00:30.000Z"],
    ["2026-12-02", "08:15:30", "2026-12-02T05:00:30.000Z"],
    ["2026-12-02", "00:00:30.123456", "2026-12-02T05:00:30.000Z"],
    ["2026-12-02", "08:00:00", "2026-12-02T05:00:30.000Z"],
  ]);

  for (const time of ["2026-02-30T08:00:30", "2026-12-02T24:00:00Z", "2026-12-02"]) {
    assert.equal(tripSchema.safeParse({ ...fields, time }).success, false);
    const request = new Request("http://localhost/api/trips", { method: "POST", body: JSON.stringify({ ...fields, status: "DRAFT", time }) });
    await assert.rejects(manageTrips(request, new URLSearchParams(), [], "test"), { status: 400, message: "Giờ xuất bến không hợp lệ." });
  }
  assert.equal(writes.length, 4);
});
