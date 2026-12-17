const { test } = require("node:test");
const assert = require("node:assert/strict");
const { renderToStaticMarkup } = require("react-dom/server");
const { load } = require("./load-ts.cjs");
const { parsePublicTripFilters, publicTripUrl, tripVehicleLabel } = load("lib/public-trip-search.ts");

test("trip search explains service failures while preserving successful empty results", async ({ mock }) => {
  const { default: TripsPage } = load("app/(client)/trips/page.tsx", {
    "next/navigation": { useRouter: () => ({}) },
  });
  const render = async () => renderToStaticMarkup(await TripsPage({ searchParams: Promise.resolve({ to: "DAD" }) }));
  const fetch = mock.method(globalThis, "fetch", async () => {
    throw new TypeError("fetch failed", { cause: { code: "ECONNREFUSED" } });
  });
  assert.match(await render(), /Không kết nối được dịch vụ chuyến xe \(kết nối bị từ chối\)/);

  fetch.mock.mockImplementation(async () => Response.json({ detail: "stack trace from upstream" }, { status: 503 }));
  const unavailable = await render();
  assert.match(unavailable, /Dịch vụ chuyến xe trả lỗi HTTP 503/);
  assert.doesNotMatch(unavailable, /stack trace/);

  fetch.mock.mockImplementation(async () => Response.json({ detail: "Điểm đến không hợp lệ" }, { status: 400 }));
  assert.match(await render(), /Điểm đến không hợp lệ/);

  fetch.mock.mockImplementation(async () => new Response("not JSON"));
  assert.match(await render(), /Dịch vụ chuyến xe trả phản hồi JSON không hợp lệ/);

  fetch.mock.mockImplementation(async () => Response.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }));
  const empty = await render();
  assert.match(empty, /Tìm thấy 0 chuyến xe/);
  assert.doesNotMatch(empty, /Không tải được kết quả tìm chuyến/);

  mock.method(AbortSignal, "timeout", () => AbortSignal.abort());
  fetch.mock.mockImplementation(async (_url, { signal }) => signal.throwIfAborted());
  assert.match(await render(), /Dịch vụ chuyến xe không phản hồi trong 7 giây/);
});

test("homepage search only offers destinations served by the selected origin", () => {
  const state = ["", ""];
  let index = 0;
  const { default: SearchWidget } = load("components/home/SearchWidget.tsx", {
    react: { useState() {
      const slot = index++;
      return [state[slot], (value) => { state[slot] = value; }];
    } },
  });
  const options = [{ from: "NHA", to: "SGN" }, { from: "HAN", to: "DAD" }, { from: "DLT", to: "DAD" }];
  function* selects(element) {
    if (element?.type === "select") yield element.props;
    for (const child of [element?.props?.children].flat()) {
      if (child?.props) yield* selects(child);
    }
  }
  const render = () => {
    index = 0;
    return [...selects(SearchWidget({ options }))];
  };
  const change = (select, value) => select.onChange({ target: { value } });
  const destinations = () => render()[1].children[1].map((option) => option.props.value);
  assert.deepEqual(destinations(), ["SGN", "DAD"]);
  change(render()[1], "DAD");
  change(render()[0], "HAN");
  assert.deepEqual(destinations(), ["DAD"]);
  assert.equal(render()[1].value, "DAD");
  change(render()[0], "NHA");
  assert.deepEqual(destinations(), ["SGN"]);
  assert.equal(render()[1].value, "");
  change(render()[0], "");
  assert.deepEqual(destinations(), ["SGN", "DAD"]);
});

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

test("quick search sends city names and stored destination codes in one request", () => {
  const { publicTrips } = load("lib/booking-api.ts", { "@/lib/spring": { spring(service, path) {
    assert.equal(service, "trip");
    return new URL(path, "http://localhost").searchParams;
  } } });
  for (const to of ["Đà Nẵng", "da nang", "DAD"]) {
    const query = publicTrips(parsePublicTripFilters({ to, from: "HAN", date: "2099-10-02", page: "2" }));
    assert.ok(query.getAll("to").includes("DAD"));
    assert.ok(query.getAll("to").includes("Đà Nẵng"));
    assert.equal(query.get("from"), "HAN");
    assert.equal(query.get("date"), "2099-10-02");
    assert.equal(query.get("page"), "1");
  }
  assert.deepEqual(publicTrips({ to: "Bến xe, Huế" }).getAll("to"), ["Bến xe, Huế"]);
  assert.deepEqual(publicTrips().getAll("to"), []);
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
