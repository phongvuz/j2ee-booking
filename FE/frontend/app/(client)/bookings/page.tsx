import Link from "next/link";
import BookingHistory from "@/components/bookings/BookingHistory";
import { orderCard, type SpringOrder } from "@/lib/booking-api";
import { positiveInteger } from "@/lib/query-params";
import { requireSession } from "@/lib/session";
import { spring, type SpringPage } from "@/lib/spring";

import { withPageErrors } from "@/components/PageError";

export default withPageErrors("Không tải được lịch sử đặt vé", async function BookingHistoryPage({ searchParams }: PageProps<"/bookings">) {
  const query = await searchParams;
  const page = positiveInteger(typeof query.page === "string" ? query.page : "", 1);
  const { token } = await requireSession(`/bookings?page=${page}`, ["CLIENT"]);
  const orders = await spring<SpringPage<SpringOrder>>("booking", `/api/v1/customer/orders?page=${page - 1}&size=20`, {}, token);
  const now = new Date();
  return <>
    <BookingHistory bookings={orders.content.map(orderCard)} now={now.getTime()} />
    <nav aria-label="Trang lịch sử vé" className="mx-auto flex max-w-4xl gap-4 px-4 pb-8 text-brand-primary">
      {page > 1 && <Link href={`/bookings?page=${page - 1}`}>Trang trước</Link>}
      {page < orders.totalPages && <Link href={`/bookings?page=${page + 1}`}>Trang sau</Link>}
    </nav>
  </>;
});
