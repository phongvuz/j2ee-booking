import { ManagePage, ManageTable, buttonClass, inputClass } from "@/components/admin/ManagePage";
import { withPageErrors } from "@/components/PageError";
import OperationForm from "@/components/admin/OperationForm";
import { buildQuery } from "@/lib/api-client";
import { paymentMethodLabels } from "@/lib/booking-money";
import { positiveInteger, tablePageSize } from "@/lib/query-params";
import { formatPrice } from "@/lib/trip-display";
import { requireSession } from "@/lib/session";
import { spring, type SpringPage } from "@/lib/spring";

type Receipt = { id: string; pnr: string; method: string | null; status: keyof typeof labels; amountVnd: number | null;
  paidAt: string | null; receivedAt: string; resolvedAt: string | null; refundReference: string | null };
const labels = { PAID: "Đã thu", REVIEW: "Cần đối soát", REFUNDED: "Đã hoàn" };
const statusClass = { PAID: "bg-emerald-100 text-emerald-800", REVIEW: "bg-amber-100 text-amber-800", REFUNDED: "bg-blue-100 text-blue-800" };

export default withPageErrors("Không tải được dữ liệu thu và hoàn tiền", async function PaymentsPage({ searchParams }: PageProps<"/admin/payments">) {
  const { token } = await requireSession("/admin/payments", ["ADMIN", "STAFF"]);
  const query = await searchParams;
  const status = typeof query.status === "string" && Object.hasOwn(labels, query.status) ? query.status : "";
  const page = positiveInteger(query.page, 1, 100000);
  const size = tablePageSize(query.limit);
  const ledger = await spring<SpringPage<Receipt>>("booking", `/api/v1/payments/ledger?${buildQuery({ status, page: page - 1, size })}`, {}, token);
  return <ManagePage title="Thu / Hoàn tiền"
    filters={<form className="flex items-end gap-3">
      <input type="hidden" name="limit" value={size} />
      <label className="grid text-sm">Trạng thái<select name="status" defaultValue={status} className={inputClass}>
        <option value="">Tất cả</option>{Object.entries(labels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
      </select></label><button className={buttonClass}>Lọc</button>
    </form>}>
    <ManageTable columns={["Mã giao dịch", "Mã đơn hàng", "Phương thức", "Trạng thái", "Số tiền", "Thời điểm", "Thao tác"]}
      result={ledger} pathname="/admin/payments" filters={{ status }} itemLabel="giao dịch"
      empty={!ledger.content.length ? "Không có giao dịch phù hợp." : undefined}>
      {ledger.content.map((receipt) => {
        const time = receipt.resolvedAt ?? receipt.paidAt ?? receipt.receivedAt;
        return <tr key={receipt.id}>
          <td className="font-semibold text-gray-900">{receipt.id}
            {receipt.refundReference && <p className="mt-1 font-normal break-all text-gray-500">Mã hoàn tiền {receipt.refundReference}</p>}
          </td>
          <td className="whitespace-nowrap font-semibold">{receipt.pnr || "—"}</td>
          <td>{receipt.method ? paymentMethodLabels[receipt.method] ?? receipt.method : "—"}</td>
          <td><span className={`inline-flex whitespace-nowrap rounded-full px-2.5 py-1 font-semibold ${statusClass[receipt.status]}`}>{labels[receipt.status]}</span></td>
          <td className="whitespace-nowrap font-semibold tabular-nums">{receipt.amountVnd !== null ? formatPrice(receipt.amountVnd) : "—"}</td>
          <td className="whitespace-nowrap"><time dateTime={time}>{new Date(time).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}</time></td>
          <td>{receipt.status === "REVIEW" && receipt.amountVnd !== null ? <details>
            <summary className="cursor-pointer whitespace-nowrap font-semibold text-brand-primary">Hoàn tiền</summary>
            <OperationForm operation="refund-review" ids={[receipt.id]} label="Ghi nhận đã hoàn" className="mt-3 w-60">
              <label className="grid text-sm">Mã hoàn tiền <input name="reference" required maxLength={120} className={inputClass} /></label>
              <label className="block text-sm"><input type="checkbox" name="confirmed" required /> Đã hoàn {formatPrice(receipt.amountVnd)} qua VNPay</label>
            </OperationForm>
          </details> : "—"}</td>
        </tr>;
      })}
    </ManageTable>
  </ManagePage>;
});
