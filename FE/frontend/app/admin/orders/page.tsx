import { ManagePage, buttonClass, cardClass, inputClass } from "@/components/admin/ManagePage";
import OperationForm from "@/components/admin/OperationForm";
import { buildQuery } from "@/lib/api-client";
import type { SpringOrder } from "@/lib/booking-api";
import { positiveInteger } from "@/lib/query-params";
import { requireSession } from "@/lib/session";
import { spring, type SpringPage } from "@/lib/spring";
import { formatPrice, resolveLocationName } from "@/lib/trip-display";

const labels = { PENDING: "Chờ thanh toán", PAID: "Đã thanh toán", CANCELLED: "Đã hủy" };

function Method({ optional = false }: { optional?: boolean }) {
  return <label className="mr-2 text-sm">Phương thức
    <select name="method" className={`${inputClass} ml-2`}>
      {optional && <option value="">Chờ thu tiền</option>}
      <option value="CASH">Tiền mặt</option><option value="BANK_TRANSFER">Chuyển khoản</option>
    </select>
  </label>;
}

export default async function OrdersPage({ searchParams }: PageProps<"/admin/orders">) {
  const { token } = await requireSession("/admin/orders", ["ADMIN", "STAFF"]);
  const query = await searchParams;
  const read = (key: string) => typeof query[key] === "string" ? query[key] : undefined;
  const rawStatus = read("status");
  const filters = {
    pnr: read("pnr")?.slice(0, 30), tripId: /^[1-9][0-9]{0,14}$/.test(read("tripId") ?? "") ? read("tripId") : undefined,
    keyword: read("keyword")?.slice(0, 150), status: rawStatus && Object.hasOwn(labels, rawStatus) ? rawStatus : undefined,
  };
  const page = positiveInteger(read("page") ?? "", 1);
  const list = await spring<SpringPage<SpringOrder>>("booking", `/api/v1/orders?${buildQuery({ ...filters, page: page - 1, size: 20 })}`, {}, token);
  return <ManagePage title="Quản lý đơn vé" previous={page > 1 ? `?${buildQuery({ ...filters, page: page - 1 })}` : undefined}
    next={page < list.totalPages ? `?${buildQuery({ ...filters, page: page + 1 })}` : undefined}
    filters={<form className="flex flex-wrap items-end gap-3" action="/admin/orders">
      <label className="grid text-sm">Tìm khách<input name="keyword" defaultValue={filters.keyword} className={inputClass} /></label>
      <label className="grid text-sm">Mã đặt chỗ<input name="pnr" defaultValue={filters.pnr} className={inputClass} /></label>
      <label className="grid text-sm">ID chuyến<input name="tripId" defaultValue={filters.tripId} type="number" min="1" className={inputClass} /></label>
      <label className="grid text-sm">Trạng thái<select name="status" defaultValue={filters.status ?? ""} className={inputClass}>
        <option value="">Tất cả</option>{Object.entries(labels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
      </select></label>
      <button className={buttonClass}>Lọc</button>
    </form>}>
    <details className={cardClass}>
      <summary className="cursor-pointer font-bold">Tạo đơn tại quầy</summary>
      <OperationForm operation="counter-create" label="Tạo đơn" confirm="Xác nhận thông tin đơn và số tiền đã thu nếu chọn phương thức thanh toán?">
        <div className="flex flex-wrap gap-3">
          <label className="grid text-sm">ID chuyến<input name="tripId" type="number" min="1" required defaultValue={filters.tripId} className={inputClass} /></label>
          <label className="grid text-sm">Mã ghế<input name="seats" placeholder="1A1, 1B1" required className={inputClass} /></label>
          <label className="grid text-sm">Tên hành khách<input name="customerName" required maxLength={150} className={inputClass} /></label>
          <label className="grid text-sm">Số điện thoại<input name="customerPhone" type="tel" required maxLength={12} className={inputClass} /></label>
          <label className="grid text-sm">Email nhận vé<input name="email" type="email" maxLength={254} className={inputClass} /></label>
        </div><Method optional />
      </OperationForm>
    </details>
    {!list.content.length && <p>Không có đơn phù hợp.</p>}
    {list.content.map((order) => <article key={order.id} className={cardClass}>
      <div className="flex flex-wrap justify-between gap-2">
        <h2 className="font-bold">{order.pnrCode} · {order.customerName}</h2>
        <p>{labels[order.status]} · {formatPrice(order.totalPrice)}</p>
      </div>
      <p className="text-sm text-slate-600">{resolveLocationName(order.departure)} đến {resolveLocationName(order.destination)} · Chuyến {order.tripId} · {order.customerPhone}</p>
      <details>
        <summary className="cursor-pointer font-semibold text-brand-primary">Vé và thao tác</summary>
        <div className="mt-3 space-y-4">
          {order.status !== "CANCELLED" && <div className="flex flex-wrap gap-4">
            <OperationForm operation="update-order" ids={[order.id]} label="Sửa thông tin khách">
              <label className="mr-2 text-sm">Tên <input name="customerName" required maxLength={150} defaultValue={order.customerName} className={inputClass} /></label>
              <label className="mr-2 text-sm">Điện thoại <input name="customerPhone" type="tel" required maxLength={12} defaultValue={order.customerPhone} className={inputClass} /></label>
            </OperationForm>
            <OperationForm operation="cancel-order" ids={[order.id]} label="Hủy đơn" confirm="Hủy tất cả vé còn hiệu lực trong đơn?"/>
            {order.status === "PENDING" && <OperationForm operation="counter-pay" ids={[order.id]} label="Xác nhận đã thu"
              confirm={`Đã thu ${formatPrice(order.tickets.filter((ticket) => ticket.status === "PENDING").reduce((sum, ticket) => sum + ticket.unitPrice, 0))}?`}><Method /></OperationForm>}
          </div>}
          {order.tickets.map((ticket) => <div key={ticket.id} className="space-y-2 border-t border-slate-200 pt-3">
            <p><strong>Ghế {ticket.seatCode}</strong> · {labels[ticket.status]} · {formatPrice(ticket.unitPrice)}</p>
            {ticket.status !== "CANCELLED"
              ? <OperationForm operation="cancel-ticket" ids={[order.id, ticket.id]} label="Hủy vé" confirm={`Hủy vé ghế ${ticket.seatCode}?`} />
              : new Date(order.expiresAt).getTime() > Date.now()
                && <OperationForm operation="restore-ticket" ids={[order.id, ticket.id]} label="Khôi phục vé" />}
            {ticket.cancellations.map((entry) => entry.refundDue
              ? <OperationForm key={entry.id} operation="refund-ticket" ids={[order.id, ticket.id, entry.id]} label="Ghi nhận hoàn vé">
                <Method />
                <label className="mr-2 text-sm"><input name="confirmed" type="checkbox" required /> Đã hoàn {formatPrice(entry.refundAmountVnd)}</label>
              </OperationForm>
              : entry.refundedAt && <p key={entry.id} className="text-sm">Đã hoàn {formatPrice(entry.refundAmountVnd)}.</p>)}
          </div>)}
        </div>
      </details>
    </article>)}
  </ManagePage>;
}
