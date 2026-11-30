import { notFound } from "next/navigation";

export const metadata = { title: "Thông tin vé và thanh toán | Nhà xe Sài Gòn", robots: { index: false, follow: false }, referrer: "no-referrer" };

export default function SuccessPage() {
  notFound();
}
