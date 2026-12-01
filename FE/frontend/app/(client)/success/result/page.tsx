import Link from "next/link";
import { requestBookingPayment } from "@/lib/vnpay-server";

export const metadata = {
  title: "Kết quả thanh toán VNPay | Nhà xe Sài Gòn",
  robots: { index: false, follow: false },
  referrer: "no-referrer",
};

export default async function SuccessPage({ searchParams }: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const parameters = new URLSearchParams();
  for (const [name, value] of Object.entries(await searchParams)) {
    if (!name.startsWith("vnp_") || value === undefined) continue;
    for (const item of Array.isArray(value) ? value : [value]) parameters.append(name, item);
  }

  let title = "Chưa có kết quả thanh toán";
  let message = "Mở thanh toán bằng mã đặt chỗ và số điện thoại.";
  let canCheckAgain = false;
  let canOpenCheckout = true;

  if (parameters.has("vnp_SecureHash") && parameters.toString().length < 8192) {
    try {
      const response = await requestBookingPayment("/status?" + parameters);
      if (!response.ok) throw new Error("Booking chưa trả kết quả.");
      const { data } = await response.json();
      switch (data) {
        case "PAID":
          title = "Thanh toán thành công";
          message = "Vé của bạn đã được xác nhận. Thông tin vé sẽ được gửi đến email bạn đã cung cấp.";
          canOpenCheckout = false;
          break;
        case "PENDING":
          // Booking chỉ trả PENDING sau khi xác thực kết quả thành công từ VNPay.
          title = "Thanh toán thành công trên VNPay";
          message = "Hệ thống đang xác nhận vé và chuẩn bị gửi email. Vui lòng không thanh toán lại.";
          canCheckAgain = true;
          canOpenCheckout = false;
          break;
        case "REVIEW":
          title = "Giao dịch cần đối soát";
          message = "Hệ thống đã ghi nhận giao dịch. Liên hệ nhà xe để kiểm tra trước khi thanh toán lại.";
          canOpenCheckout = false;
          break;
        case "REFUNDED":
          title = "Giao dịch đã được hoàn tiền";
          message = "Nhà xe đã ghi nhận hoàn tiền cho giao dịch này.";
          canOpenCheckout = false;
          break;
        case "FAILED":
          title = "Giao dịch chưa thành công";
          message = "Có thể thử lại nếu đơn vé vẫn còn hạn thanh toán.";
          break;
        default:
          title = "Kết quả VNPay không hợp lệ";
          message = "Hãy mở lại kết quả từ trang VNPay.";
      }
    } catch {
      title = "Chưa kiểm tra được kết quả";
      message = "Vui lòng kiểm tra lại sau.";
      canCheckAgain = true;
      canOpenCheckout = false;
    }
  }

  return <div className="mx-auto w-full max-w-lg px-4 py-12">
    <section className="rounded-2xl border border-brand-border bg-white p-6">
      <h1 className="text-2xl font-bold">{title}</h1>
      <p className="mt-2 text-slate-600">{message}</p>
      {canCheckAgain && <form action="/success" method="get" className="mt-5">
        {Array.from(parameters, ([name, value], index) =>
          <input key={index} type="hidden" name={name} value={value} />,
        )}
        <button type="submit" className="rounded-lg bg-brand-primary px-4 py-2 font-semibold text-white hover:bg-brand-dark">
          Kiểm tra lại
        </button>
      </form>}
      <Link href={canOpenCheckout ? "/payment" : "/"}
        className="mt-5 inline-block font-semibold text-brand-primary hover:underline">
        {canOpenCheckout ? "Đến trang thanh toán" : "Về trang chủ"}
      </Link>
    </section>
  </div>;
}
