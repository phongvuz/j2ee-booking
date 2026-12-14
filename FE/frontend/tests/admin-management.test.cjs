const assert = require("node:assert/strict");
const { test } = require("node:test");
const React = require("react");
const { renderToStaticMarkup } = require("react-dom/server");
const { load } = require("./load-ts.cjs");

test("bus list keeps the searchable fleet code and the unfiltered fleet total", async () => {
  const { manageBuses } = load("lib/admin-adapter.ts", {
    "@/lib/spring": { spring: async (_, path) => {
      if (path === "/api/buses/stats") return { activeBuses: 3, maintenanceBuses: 2, inactiveBuses: 1 };
      assert.equal(new URL(path, "http://test").searchParams.get("search"), "BUS-51");
      return { content: [{ id: 4, busCode: "BUS-51", status: "ACTIVE" }], page: 0, size: 10, totalPages: 1, totalElements: 1 };
    } },
  });
  const result = await manageBuses(new Request("http://test"), new URLSearchParams({ search: "BUS-51" }), [], "admin");
  assert.equal(result.data[0].busCode, "BUS-51");
  assert.equal(result.data[0].id, "4");
  assert.equal(result.stats.total, 6);
  assert.equal(result.pagination.total, 1);
});

test("dispatch passes the departure check and excludes the trip being edited", async () => {
  const { dispatchOptions } = load("lib/admin-adapter.ts", {
    "@/lib/spring": { spring: async (_, path) => {
      const query = new URL(path, "http://test").searchParams;
      assert.equal(query.get("departing"), "true");
      assert.equal(query.get("excludeTripId"), "9");
      return [{ driverId: 7, available: false, reason: "Bận chuyến khác" }];
    } },
  });
  const query = new URLSearchParams({ time: "2026-12-18T08:00", endsAt: "2026-12-18T10:00", excludeTripId: "9", departing: "true" });
  assert.equal((await dispatchOptions(query, "admin")).drivers[0].available, false);
});

test("employee resignation dialog identifies the employee and offers the supported action", () => {
  const { DeleteConfirmModal } = load("components/admin/employees/DeleteConfirmModal.tsx");
  const html = renderToStaticMarkup(React.createElement(DeleteConfirmModal, {
    isOpen: true, employee: { id: "4", msnv: "EMP-41", name: "An" },
  }));
  assert.match(html, /EMP-41/);
  assert.match(html, /Chuyển sang Đã nghỉ việc/);
  assert.doesNotMatch(html, /Xóa vĩnh viễn/i);
});
