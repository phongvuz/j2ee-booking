const { test } = require("node:test");
const assert = require("node:assert/strict");
const { renderToStaticMarkup } = require("react-dom/server");
const { createElement } = require("react");
const { load } = require("./load-ts.cjs");
const { mergeTripLocations, sameTripLocation } = load("lib/trip-locations.ts");

test("location options deduplicate supplied labels without canonicalizing", () => {
  const options = mergeTripLocations(["Sài Gòn", "Bến xe Miền Đông cũ", "Sài Gòn", "", "  "]);
  assert.ok(!options.includes("Hồ Chí Minh"));
  assert.ok(options.includes("Sài Gòn"));
  assert.ok(options.includes("Bến xe Miền Đông cũ"));
  assert.equal(options.filter((value) => value === "Sài Gòn").length, 1);
  assert.equal(options.includes(""), false);
  assert.equal(sameTripLocation(" Huế ", "HUẾ"), true);
  assert.equal(sameTripLocation("Huế", "Đà Lạt"), false);
});

test("create and edit forms use native selects and retain legacy routes absent from fetched options", () => {
  const { TripModal } = load("components/admin/trips/TripModal.tsx");
  const base = { isOpen: true, onClose: () => {}, onSubmit: async () => ({ success: true }), locations: ["Huế"] };
  const createHtml = renderToStaticMarkup(createElement(TripModal, { ...base, mode: "create" }));
  assert.match(createHtml, /<select id="trip-from" name="from"/);
  assert.match(createHtml, /<select id="trip-to" name="to"/);
  const editHtml = renderToStaticMarkup(createElement(TripModal, {
    ...base, mode: "edit", initialData: {
      id: 42, from: "Bến xe Miền Đông cũ", to: "Bến xe Miền Tây cũ", time: "2099-12-02T00:00:37Z", price: 100000, totalSeats: 34,
    },
  }));
  const fromSelect = editHtml.match(/<select id="trip-from"[\s\S]*?<\/select>/)[0];
  const toSelect = editHtml.match(/<select id="trip-to"[\s\S]*?<\/select>/)[0];
  assert.ok(fromSelect.includes('<option value="Bến xe Miền Đông cũ" selected="">'));
  assert.ok(fromSelect.includes('<option value="Bến xe Miền Tây cũ" disabled="">'));
  assert.ok(toSelect.includes('<option value="Bến xe Miền Tây cũ" selected="">'));
  assert.ok(toSelect.includes('<option value="Bến xe Miền Đông cũ" disabled="">'));
});
