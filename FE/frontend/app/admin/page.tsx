import Link from "next/link";
import { withPageErrors } from "@/components/PageError";
import { ManagePage, cardClass } from "@/components/admin/ManagePage";
import { formatDepartureDate } from "@/lib/trip-search";
import { formatPrice } from "@/lib/trip-display";
import { requireSession } from "@/lib/session";
import { spring } from "@/lib/spring";

type Dashboard = {
  revenueVnd: number; ticketsSold: number; receivedVnd: number; refundedVnd: number; refundDue: number; amountDue: number;
  activeBuses: number; totalUsers: number; employees: { working: number };
  daily: { period: string; revenueVnd: number; ticketsSold: number }[];
  recentOrders: { id: number; pnrCode: string; customerName: string; status: string; totalPrice: number }[];
  systemAlerts: { id: string; title: string; message: string }[];
};

export default withPageErrors("Không tải được bảng điều khiển", async function DashboardPage() {
  const { token } = await requireSession("/admin", ["ADMIN"]);
  const today = formatDepartureDate(new Date());
  const { data: stats } = await spring<{ data: Dashboard }>("employee",
    `/dashboard/stats?from=${today.slice(0, 7)}-01&to=${today}`, {}, token);
  const daily = stats.daily.find((period) => period.period === today);
  const cards = [
    ["Doanh thu tháng này", formatPrice(stats.revenueVnd)], ["Doanh thu hôm nay", formatPrice(daily?.revenueVnd ?? 0)],
    ["Vé bán hôm nay", daily?.ticketsSold ?? 0], ["Còn phải thu", formatPrice(stats.amountDue)],
    ["Chờ hoàn vé", formatPrice(stats.refundDue)], ["Xe đang hoạt động", stats.activeBuses],
    ["Nhân viên đang làm việc", stats.employees.working], ["Tài khoản", stats.totalUsers],
  ];
  return <ManagePage title="Bảng điều khiển">
    <dl className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">{cards.map(([label, value]) => <div key={label} className={cardClass}>
      <dt className="text-sm text-slate-600">{label}</dt><dd className="text-xl font-bold">{value}</dd>
    </div>)}</dl>
    <div className="grid gap-4 lg:grid-cols-2">
      <section className={cardClass}>
        <h2 className="font-bold">Đơn gần đây</h2>
        {stats.recentOrders.length === 0 && <p>Chưa có đơn vé.</p>}
        {stats.recentOrders.map((order) => <Link key={order.id} href={`/admin/orders?pnr=${encodeURIComponent(order.pnrCode)}`}
          className="block border-t border-slate-100 pt-2 text-sm text-brand-primary">{order.pnrCode} · {order.customerName} · {formatPrice(order.totalPrice)}</Link>)}
      </section>
      <section className={cardClass}>
        <h2 className="font-bold">Cảnh báo vận hành</h2>
        {stats.systemAlerts.length === 0 && <p>Không có cảnh báo.</p>}
        {stats.systemAlerts.map((alert) => <div key={alert.id}><p className="font-semibold">{alert.title}</p><p className="text-sm">{alert.message}</p></div>)}
      </section>
    </div>
  </ManagePage>;
});
