import { ManagePage, buttonClass, cardClass, inputClass } from "@/components/admin/ManagePage";
import OperationForm from "@/components/admin/OperationForm";
import { buildQuery } from "@/lib/api-client";
import { positiveInteger } from "@/lib/query-params";
import { formatPrice } from "@/lib/trip-display";
import { requireSession } from "@/lib/session";
import { spring, type SpringPage } from "@/lib/spring";

type Receipt = { id: string; orderId: number; method: string; status: string; amountVnd: number; paidAt: string; refundReference?: string };
const labels: Record<string, string> = { PAID: "Đã thu", REVIEW: "Cần đối soát", REFUNDED: "Đã hoàn" };

export default async function PaymentsPage({ searchParams }: PageProps<"/admin/payments">) {
  const { token } = await requireSession("/admin/payments", ["ADMIN", "STAFF"]);
  const query = await searchParams;
  const status = typeof query.status === "string" && Object.hasOwn(labels, query.status) ? query.status : "";
  const page = positiveInteger(typeof query.page === "string" ? query.page : "", 1);
  const ledger = await spring<SpringPage<Receipt>>("booking", `/api/v1/payments/ledger?${buildQuery({ status, page: page - 1, size: 20 })}`, {}, token);
  return <ManagePage title="Thanh toán và đối soát"
    previous={page > 1 ? `?${buildQuery({ status, page: page - 1 })}` : undefined}
    next={page < ledger.totalPages ? `?${buildQuery({ status, page: page + 1 })}` : undefined}
    filters={<form className="flex items-end gap-3">
      <label className="grid text-sm">Trạng thái<select name="status" defaultValue={status} className={inputClass}>
        <option value="">Tất cả</option>{Object.entries(labels).map(([key, label]) => <option key={key} value={key}>{label}</option>)}
      </select></label><button className={buttonClass}>Lọc</button>
    </form>}>
    {ledger.content.length === 0 && <p>Không có giao dịch phù hợp.</p>}
    {ledger.content.map((receipt) => <article key={receipt.id} className={cardClass}>
      <div className="flex flex-wrap justify-between gap-2">
        <h2 className="font-bold">{receipt.id} · Đơn #{receipt.orderId}</h2><p>{labels[receipt.status]} · {formatPrice(receipt.amountVnd)}</p>
      </div>
      <p className="text-sm text-slate-600">{receipt.method} · {new Date(receipt.paidAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}</p>
      {receipt.refundReference && <p className="text-sm">Mã hoàn tiền {receipt.refundReference}</p>}
      {receipt.status === "REVIEW" && <OperationForm operation="refund-review" ids={[receipt.id]} label="Ghi nhận đã hoàn">
        <label className="mr-3 text-sm">Mã hoàn tiền <input name="reference" required maxLength={120} className={inputClass} /></label>
        <label className="mr-3 text-sm"><input type="checkbox" name="confirmed" required /> Đã hoàn {formatPrice(receipt.amountVnd)} qua VNPay</label>
      </OperationForm>}
    </article>)}
  </ManagePage>;
}
