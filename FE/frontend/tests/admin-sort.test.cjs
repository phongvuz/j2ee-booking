const { test } = require("node:test");
const assert = require("node:assert/strict");
const { load } = require("./load-ts.cjs");
const { renderToStaticMarkup } = require("react-dom/server");

test("payment sorting preserves the review filter in result links", () => {
  const PaymentHistory = load("components/admin/payments/PaymentHistory.tsx", {
    "next/link": { default: ({ href, children }) => require("react").createElement("a", { href }, children) },
    "@/components/admin/TableSortNavigation": { TableSortNavigation: () => null },
    "@/lib/query-params": load("lib/query-params.ts"),
    "@/lib/admin-table-sort": load("lib/admin-table-sort.ts"),
    "@/lib/booking-money": { paymentMethodLabels: {} },
  }).default;
  const html = renderToStaticMarkup(PaymentHistory({
    params: { review: "1", sortBy: "amount", sortOrder: "asc" },
    ledger: [], ledgerCount: 0, ledgerPage: 1, ledgerPages: 1,
    payments: [], count: 12, page: 1, pages: 2,
  }));
  assert.match(html, /sortBy=amount&amp;sortOrder=asc&amp;review=1&amp;page=2/);
});
