const { test } = require("node:test");
const assert = require("node:assert/strict");
const { renderToStaticMarkup } = require("react-dom/server");
const { load } = require("./load-ts.cjs");
const { parsePublicTripFilters, publicTripUrl, tripVehicleLabel } = load("lib/public-trip-search.ts");

test("public filter URLs preserve all selections across pages and accept repeated query keys", () => {
  const filters = parsePublicTripFilters({
    from: [" Hồ Chí Minh ", "ignored"], to: "Huế", date: "2099-10-02", page: "3",
    times: ["morning", "night,morning,invalid"], vehicles: "sleeper,other,invalid",
  });
  const url = new URL(publicTripUrl(filters, 4), "http://localhost");
  assert.equal(url.searchParams.get("from"), "Hồ Chí Minh");
  assert.equal(url.searchParams.get("to"), "Huế");
  assert.equal(url.searchParams.get("date"), "2099-10-02");
  assert.equal(url.searchParams.get("times"), "morning,night");
  assert.equal(url.searchParams.get("vehicles"), "sleeper,other");
  assert.equal(url.searchParams.get("page"), "4");
  assert.equal(new URL(publicTripUrl(filters, 1), "http://localhost").searchParams.has("page"), false);
  assert.equal(parsePublicTripFilters({ page: "-4", date: "2099-02-30" }).page, 1);
});

test("vehicle labels use the assigned bus type and page links keep active filters", () => {
  assert.equal(tripVehicleLabel(22), "Limousine 22 phòng");
  assert.equal(tripVehicleLabel(34), "Giường nằm 34 chỗ");
  assert.equal(tripVehicleLabel(36), "Xe 36 chỗ");
  assert.equal(tripVehicleLabel(34, "Limousine 34 chỗ"), "Limousine 34 chỗ");
  const { default: TripFilter } = load("components/trips/TripFilter.tsx", {
    "next/navigation": { useRouter: () => ({ push: () => {} }) },
  });
  const html = renderToStaticMarkup(require("react").createElement(TripFilter, {
    initialTrips: [
      { id: 1, from: "A", to: "B", time: "2099-10-02T00:00:00Z", price: 100000, availableSeats: 1, capacity: 34, busId: "BUS-A", bus: { id: "BUS-A", capacity: 34, type: "Giường nằm 34 chỗ", plate: "51B-10001" } },
      { id: 2, from: "A", to: "B", time: "2099-10-02T00:00:00Z", price: 100000, availableSeats: 20, capacity: 36, busId: "BUS-B", bus: { id: "BUS-B", capacity: 36, type: "Xe 36 chỗ", plate: "51B-10002" } },
    ],
    filters: parsePublicTripFilters({ from: "A", times: "morning", vehicles: "sleeper,other" }),
    pagination: { page: 1, limit: 10, total: 12, totalPages: 2 },
  }));
  assert.match(html, /Giường nằm 34 chỗ/);
  assert.match(html, /Xe 36 chỗ/);
  assert.equal(html.includes("Limousine 22 phòng"), false);
  assert.ok(html.includes("times=morning&amp;vehicles=sleeper%2Cother&amp;page=2"));
  assert.match(html, /Tìm thấy 12 chuyến xe/);
});
