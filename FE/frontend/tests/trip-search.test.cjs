const { test } = require("node:test");
const assert = require("node:assert/strict");
const { load } = require("./load-ts.cjs");
const { getDepartureDayRange, formatDepartureDate } = load("lib/trip-search.ts");

test("departure day parsing rejects invalid dates and supports leap years", () => {
  for (const date of ["", "2026-02-30", "2026-13-01", "02/10/2026"]) {
    assert.equal(getDepartureDayRange(date), null);
  }
  const leapDay = getDepartureDayRange("2028-02-29");
  assert.equal(leapDay.gte.toISOString(), "2028-02-28T17:00:00.000Z");
  assert.equal(leapDay.lt.toISOString(), "2028-02-29T17:00:00.000Z");
  assert.equal(formatDepartureDate("2026-10-01T21:00:00Z"), "2026-10-02");
});
