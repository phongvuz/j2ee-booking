import { ManagePage, ManageTable, buttonClass, cardClass, inputClass } from "@/components/admin/ManagePage";
import { withPageErrors } from "@/components/PageError";
import OperationForm from "@/components/admin/OperationForm";
import { buildQuery } from "@/lib/api-client";
import type { SpringOrder } from "@/lib/booking-api";
import { positiveInteger, tablePageSize } from "@/lib/query-params";
import { requireSession } from "@/lib/session";
import { spring, type SpringPage } from "@/lib/spring";
import { formatPrice, resolveLocationName } from "@/lib/trip-display";

const labels = { PENDING: "Chờ thanh toán", PAID: "Đã thanh toán", CANCELLED: "Đã hủy" };
const filterLabels = { ...labels, REFUNDED: "Đã hoàn" };
const statusClass = { PENDING: "bg-amber-100 text-amber-800", PAID: "bg-emerald-100 text-emerald-800", CANCELLED: "bg-rose-100 text-rose-800" };

function Method({ optional = false }: { optional?: boolean }) {
  return <label className="mr-2 text-sm">Phương thức
    <select name="method" className={`${inputClass} ml-2`}>
      {optional && <option value="">Chờ thu tiền</option>}
      <option value="CASH">Tiền mặt</option><option value="BANK_TRANSFER">Chuyển khoản</option>
    </select>
  </label>;
}

export default withPageErrors("Không tải được danh sách đơn hàng", async function OrdersPage({ searchParams }: PageProps<"/admin/orders">) {
  const { token } = await requireSession("/admin/orders", ["ADMIN", "STAFF"]);
  const query = await searchParams;
  const read = (key: string) => typeof query[key] === "string" ? query[key] : undefined;
  const rawStatus = read("status");
  const filters = {
    pnr: read("pnr")?.slice(0, 30), tripId: /^[1-9][0-9]{0,14}$/.test(read("tripId") ?? "") ? read("tripId") : undefined,
    keyword: read("keyword")?.slice(0, 150), status: rawStatus && Object.hasOwn(filterLabels, rawStatus) ? rawStatus : undefined,
  };
  const page = positiveInteger(read("page"), 1, 100000);
  const size = tablePageSize(query.limit);
  const apiFilters = filters.status === "REFUNDED" ? { ...filters, status: undefined, refunded: true } : filters;
  const list = await spring<SpringPage<SpringOrder>>("booking", `/api/v1/orders?${buildQuery({ ...apiFilters, page: page - 1, size })}`, {}, token);
  return <ManagePage title="Quản lý đơn hàng"
    filters={<form className="flex flex-wrap items-end gap-3" action="/admin/orders">
      <input type="hidden" name="limit" value={size} />
      <label className="grid text-sm">Tìm khách<input name="keyword" defaultValue={filters.keyword} className={inputClass} /></label>
      <label className="grid text-sm">Mã đặt chỗ<input name="pnr" defaultValue={filters.pnr} className={inputClass} /></label>
      <label className="grid text-sm">ID chuyến<input name="tripId" defaultValue={filters.tripId} type="number" min="1" className={inputClass} /></label>
      <label className="grid text-sm">Trạng thái<select name="status" defaultValue={filters.status ?? ""} className={inputClass}>
        <option value="">Tất cả</option>{Object.entries(filterLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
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
    <ManageTable columns={["Mã đặt chỗ", "Khách hàng", "Chuyến xe", "Trạng thái", "Tổng tiền", "Thao tác"]}
      result={list} pathname="/admin/orders" filters={filters} itemLabel="đơn hàng"
      empty={!list.content.length ? "Không có đơn phù hợp." : undefined}>
      {list.content.map((order) => <tr key={order.id}>
        <td><h2 className="whitespace-nowrap font-bold text-gray-900">{order.pnrCode}</h2></td>
        <td><p className="font-semibold text-gray-900">{order.customerName}</p><p className="mt-1 text-gray-500">{order.customerPhone}</p></td>
        <td><p>{resolveLocationName(order.departure)} đến {resolveLocationName(order.destination)}</p><p className="mt-1 text-gray-500">Chuyến #{order.tripId}</p></td>
        <td><span className={`inline-flex whitespace-nowrap rounded-full px-2.5 py-1 font-semibold ${statusClass[order.status]}`}>{labels[order.status]}</span></td>
        <td className="whitespace-nowrap font-semibold tabular-nums">{formatPrice(order.totalPrice)}</td>
        <td><details>
          <summary className="cursor-pointer whitespace-nowrap font-semibold text-brand-primary">Vé và thao tác</summary>
          <div className="mt-3 w-72 space-y-4">
            {order.status !== "CANCELLED" && <div className="flex flex-wrap gap-4">
              <OperationForm operation="update-order" ids={[order.id]} label="Sửa thông tin khách">
                <label className="grid text-sm">Tên <input name="customerName" required maxLength={150} defaultValue={order.customerName} className={inputClass} /></label>
                <label className="grid text-sm">Điện thoại <input name="customerPhone" type="tel" required maxLength={12} defaultValue={order.customerPhone} className={inputClass} /></label>
              </OperationForm>
              <OperationForm operation="cancel-order" ids={[order.id]} label="Hủy đơn" confirm="Hủy tất cả vé còn hiệu lực trong đơn?" />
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
        </details></td>
      </tr>)}
    </ManageTable>
  </ManagePage>;
});
