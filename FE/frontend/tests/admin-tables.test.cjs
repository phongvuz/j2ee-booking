const { test } = require("node:test");
const assert = require("node:assert/strict");
const { Children, createElement } = require("react");
const { renderToStaticMarkup } = require("react-dom/server");
const { load } = require("./load-ts.cjs");

function findControl(element, predicate) {
  if (predicate(element)) return element;
  for (const child of Children.toArray(element?.props?.children)) {
    const match = findControl(child, predicate);
    if (match) return match;
  }
}

test("management pages render rows and preserve their operations and filtered pagination", async () => {
  const cases = [
    ["orders", { status: "PENDING" }, { id: 1, pnrCode: "PNR-TEST", customerName: "Khách thử", departure: "SGN",
      destination: "DLT", status: "PENDING", tickets: [], totalPrice: 300000 }, "PNR-TEST", "counter-pay", "status=PENDING"],
    ["payments", { status: "REVIEW" }, { id: "VNP-TEST", pnr: "PNR-PAYMENT", status: "REVIEW", amountVnd: 300000,
      method: "VNPAY", receivedAt: "2026-12-08T01:15:00Z" }, "VNP-TEST", "refund-review", "status=REVIEW"],
    ["users", {}, { id: 2, username: "test-user", role: "STAFF", status: "ACTIVE" }, "test-user", "role", "page=2"],
  ];
  for (const [resource, query, row, label, operation, pageFilter] of cases) {
    const Page = load(`app/admin/${resource}/page.tsx`, {
      "@/lib/session": { requireSession: async () => ({ token: "test" }) },
      "@/lib/spring": { spring: async (_service, url) => {
        const params = new URL(url, "http://localhost").searchParams;
        assert.equal(params.get("size"), "10");
        assert.equal(params.get("page"), "0");
        return { content: [row], page: 0, size: 10, totalElements: 23, totalPages: 3 };
      } },
      "next/navigation": { useRouter: () => ({}) },
      "@/components/admin/OperationForm": { default: (props) => createElement("form", { "data-operation": props.operation }, props.children) },
    }).default;
    const html = renderToStaticMarkup(await Page({ searchParams: Promise.resolve({ ...query, limit: "10" }) }));
    assert.match(html, /<table[^>]*>.*<thead[^>]*>.*<tbody/s);
    assert.ok(html.includes(label));
    assert.ok(html.includes(`data-operation="${operation}"`));
    const nextPage = html.match(/href="[^"]*page=2[^"]*"/)?.[0];
    assert.ok(nextPage?.includes(pageFilter));
    assert.ok(nextPage.includes("limit=10"));
    assert.match(html, /aria-current="page"/);
    assert.match(html, /title="Trang 3"/);
    assert.match(html, />23<\/span>/);
    if (resource === "payments") assert.match(html, />PNR-PAYMENT<\/td>/);
  }
});

test("changing the page size returns to page one and keeps the active filters", () => {
  let destination;
  const { EmployeePagination } = load("components/admin/employees/EmployeePagination.tsx", {
    "next/navigation": { useRouter: () => ({ push: (href) => { destination = href; } }) },
  });
  const pagination = EmployeePagination({
    pagination: { page: 4, limit: 10, total: 82, totalPages: 9 },
    route: { pathname: "/admin/payments", filters: { status: "REFUNDED" } },
  });
  findControl(pagination, el => el?.type === "select").props.onChange({ target: { value: "50" } });
  assert.equal(destination, "/admin/payments?status=REFUNDED&page=1&limit=50");
});

test("client pagination navigates back after the last page disappears and resets on resize", () => {
  const { EmployeePagination } = load("components/admin/employees/EmployeePagination.tsx", {
    "next/navigation": { useRouter: () => ({}) },
  });
  const calls = [];
  const view = EmployeePagination({
    pagination: { page: 3, limit: 10, total: 20, totalPages: 2 }, itemLabel: "nhân viên",
    onPageChange: page => calls.push(["page", page]), onLimitChange: limit => calls.push(["limit", limit]),
  });
  assert.match(renderToStaticMarkup(view), /20<\/span> nhân viên/);
  assert.equal(findControl(view, el => el?.props?.title === "Trang tiếp").props.disabled, true);
  findControl(view, el => el?.props?.title === "Trang trước").props.onClick();
  findControl(view, el => el?.type === "select").props.onChange({ target: { value: "20" } });
  assert.deepEqual(calls, [["page", 2], ["page", 1], ["limit", 20]]);
});

test("active bus details show the stored creation time and label missing legacy timestamps", () => {
  const { BusDetailModal } = load("components/admin/buses/BusDetailModal.tsx");
  const renderBus = (createdAt) => renderToStaticMarkup(createElement(BusDetailModal, {
    isOpen: true, onClose() {}, onEdit() {}, bus: {
      id: "1", plate: "51B-123.45", status: "Đang hoạt động", type: "Limousine", capacity: 22, createdAt,
    },
  }));
  assert.match(renderBus("2026-12-08T01:15:00Z"), /<time dateTime="2026-12-08T01:15:00Z"[^>]*>08:15/);
  assert.match(renderBus(null), /Chưa có dữ liệu/);
});
