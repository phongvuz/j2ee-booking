const { test } = require("node:test");
const assert = require("node:assert/strict");
const { Children, createElement } = require("react");
const { renderToStaticMarkup } = require("react-dom/server");
const { load } = require("./load-ts.cjs");

test("customer and admin pages display the service that prevented loading", async ({ mock }) => {
  mock.method(globalThis, "fetch", async () => {
    throw new TypeError("fetch failed", { cause: { code: "ECONNREFUSED" } });
  });
  for (const [file, title, service] of [
    ["admin/page.tsx", "bảng điều khiển", "nhân sự"],
    ["admin/users/page.tsx", "danh sách tài khoản", "đăng nhập"],
    ["admin/orders/page.tsx", "danh sách đơn hàng", "đặt vé"],
    ["admin/payments/page.tsx", "dữ liệu thu và hoàn tiền", "đặt vé"],
    ["(client)/bookings/page.tsx", "lịch sử đặt vé", "đặt vé"],
    ["(client)/profile/page.tsx", "hồ sơ tài khoản", "đăng nhập"],
  ]) {
    const { default: Page } = load(`app/${file}`, {
      "@/lib/session": { requireSession: async () => ({ token: "test", user: { role: "CLIENT" } }) },
    });
    const html = renderToStaticMarkup(await Page({ searchParams: Promise.resolve({}) }));
    assert.ok(html.includes(`Không tải được ${title}`), file);
    assert.ok(html.includes(`Không kết nối được dịch vụ ${service} (kết nối bị từ chối).`), file);
  }
});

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
  function findSelect(element) {
    if (element?.type === "select") return element;
    for (const child of Children.toArray(element?.props?.children)) {
      const select = findSelect(child);
      if (select) return select;
    }
  }
  findSelect(pagination).props.onChange({ target: { value: "50" } });
  assert.equal(destination, "/admin/payments?status=REFUNDED&page=1&limit=50");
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
