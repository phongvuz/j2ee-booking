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

test("order actions use the native modal controls", () => {
  const calls = [];
  const { default: Dialog } = load("components/admin/OrderActionsDialog.tsx", {
    react: { ...require("react"), useId: () => "order-dialog", useRef: () => ({
      current: { showModal: () => calls.push("open"), close: () => calls.push("close") },
    }) },
  });
  const view = Dialog({ pnr: "PNR-TEST", children: null });
  findControl(view, el => el?.props?.["aria-haspopup"] === "dialog").props.onClick();
  findControl(view, el => el?.type === "button" && el.props.children === "Đóng").props.onClick();
  assert.deepEqual(calls, ["open", "close"]);
});

test("counter seat dialog blocks booked and held seats and clears selections when the trip changes", () => {
  const states = new Map();
  let slots, index;
  const react = {
    useState(initial) {
      const slot = index++;
      slots[slot] ??= initial;
      const state = slots;
      return [state[slot], (value) => { state[slot] = value; }];
    },
    useCallback: (fn) => fn, useEffect() {}, useId: () => "seat-dialog", useRef: () => ({ current: null }),
  };
  const trips = [73, 74].map((tripId) => ({ tripId, departure: "SGN", destination: "DLT",
    departsAt: "2099-01-01T12:00:00+07:00", bus: { seatCount: 22 } }));
  const SeatMap = () => null;
  const { default: CounterOrderForm } = load("components/admin/CounterOrderForm.tsx", {
    react,
    "@/components/trips/SeatMap": { default: SeatMap },
    "@/components/admin/OperationForm": { default: () => null },
    "@/hooks/useRemoteData": { useRemoteData: (_load, initial) => ({
      data: initial === null ? { content: trips, totalPages: 1 } : [
        { seat: "1B1", booked: true }, { seat: "2B5", booked: false, mine: true },
      ], loading: false, refresh() {},
    }) },
  });
  const render = ({ type, props }) => {
    if (!states.has(type)) states.set(type, []);
    slots = states.get(type);
    index = 0;
    return type(props);
  };
  const form = createElement(CounterOrderForm, {});
  render(form).props.onToggle({ currentTarget: { open: true } });
  const renderFields = () => render(render(form).props.children[1]);
  const fields = renderFields();
  assert.ok(fields.props.submitDisabled);
  const chooseTrip = (id) => findControl(renderFields(), el => el?.type === "select").props.onChange({ target: { value: id } });
  chooseTrip("73");
  findControl(renderFields(), el => el?.props?.["aria-haspopup"] === "dialog").props.onClick();
  const renderDialog = () => render(findControl(renderFields(), el => el?.props?.trip?.tripId === 73));
  const seatMap = findControl(renderDialog(), el => el?.type === SeatMap).props;
  assert.equal(seatMap.seats.find((seat) => seat.id === "B01").isBooked, true);
  assert.deepEqual(seatMap.remoteSeatNumbers, ["B05"]);
  seatMap.onToggleSeat("A05");
  findControl(renderDialog(), el => el?.props?.children === "Xác nhận ghế").props.onClick();
  const seatField = () => findControl(renderFields(), el => el?.props?.name === "seats");
  assert.equal(seatField().props.value, "2A5");
  assert.equal(renderFields().props.submitDisabled, false);
  chooseTrip("74");
  assert.equal(seatField().props.value, "");
  assert.equal(renderFields().props.submitDisabled, true);
});

test("management pages render rows and preserve their operations and filtered pagination", async () => {
  const cases = [
    ["orders", { status: "PENDING" }, { id: 1, pnrCode: "PNR-TEST", customerName: "Khách thử", departure: "SGN",
      destination: "DLT", status: "PENDING", expiresAt: "2099-01-01T00:00:00Z", totalPrice: 300000, tickets: [
        { id: 2, seatCode: "1A1", status: "PENDING", unitPrice: 300000, cancellations: [] },
        { id: 3, seatCode: "1B1", status: "CANCELLED", unitPrice: 300000, cancellations: [{ id: 4, refundDue: true, refundAmountVnd: 300000 }] },
      ] }, "PNR-TEST", "counter-pay", "status=PENDING"],
    ["payments", { status: "REVIEW" }, { id: "VNP-TEST", pnr: "PNR-PAYMENT", status: "REVIEW", amountVnd: 300000,
      method: "VNPAY", receivedAt: "2026-12-08T01:15:00Z" }, "VNP-TEST", "refund-review", "status=REVIEW"],
    ["users", {}, { id: 2, username: "test-user", role: "STAFF", status: "ACTIVE" }, "test-user", "role", "page=2"],
    ["users", {}, { id: 3, username: "locked-user", role: "CLIENT", status: "BLOCKED" }, "Đã khóa", "account-status", "page=2"],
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
    if (operation === "account-status") assert.match(html, /name="status" value="ACTIVE"/);
    const nextPage = html.match(/href="[^"]*page=2[^"]*"/)?.[0];
    assert.ok(nextPage?.includes(pageFilter));
    assert.ok(nextPage.includes("limit=10"));
    assert.match(html, /aria-current="page"/);
    assert.match(html, /title="Trang 3"/);
    assert.match(html, />23<\/span>/);
    if (resource === "orders") {
      assert.match(html, /aria-haspopup="dialog"[^>]*>Vé và thao tác<\/button>/);
      const dialog = html.match(/<dialog\b[^>]*aria-labelledby="[^"]+"[^>]*>(.*?)<\/dialog>/s)?.[1];
      assert.ok(dialog?.includes("Vé và thao tác · PNR-TEST"));
      for (const action of ["update-order", "cancel-order", "counter-pay", "cancel-ticket", "restore-ticket", "refund-ticket"]) {
        assert.ok(dialog.includes(`data-operation="${action}"`), action);
      }
    }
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
