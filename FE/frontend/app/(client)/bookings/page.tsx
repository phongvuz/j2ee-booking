import { redirect } from "next/navigation";

export const metadata = { title: "Lịch sử đặt vé | Nhà xe Sài Gòn" };

export default function BookingHistoryPage() {
  redirect("/login?next=/bookings");
}
