import Link from "next/link";
import { FiCheckCircle } from "react-icons/fi";
import { formatPrice } from "@/lib/trip-display";
import { requestBookingPayment } from "@/lib/vnpay-server";
import { ApiError } from "@/lib/api-client";
import { springPageError } from "@/lib/spring";

export const metadata = {
  title: "Kết quả thanh toán VNPay | Nhà xe Sài Gòn",
  robots: { index: false, follow: false },
  referrer: "no-referrer",
};

export default async function SuccessPage({ searchParams }: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const parameters = new URLSearchParams();
  const query = await searchParams;
  for (const [name, value] of Object.entries(query)) {
    if (!name.startsWith("vnp_") || value === undefined) continue;
    for (const item of Array.isArray(value) ? value : [value]) parameters.append(name, item);
  }

  let title = "Chưa có kết quả thanh toán";
  let message = query.callbackError === "too_long" || parameters.toString().length >= 8192
    ? "Dữ liệu trả về từ VNPay vượt quá độ dài cho phép."
    : "Thiếu chữ ký xác thực từ VNPay. Hãy mở lại kết quả từ trang VNPay.";
  let canCheckAgain = false;
  let canOpenCheckout = true;
  let paid = false;

  if (parameters.has("vnp_SecureHash") && parameters.toString().length < 8192) {
    try {
      const response = await requestBookingPayment("/status?" + parameters);
      if (!response.ok) throw new ApiError(`Dịch vụ thanh toán trả lỗi HTTP ${response.status} khi kiểm tra giao dịch.`, response.status);
      const result = await response.json().catch(() => null);
      if (!result) throw new ApiError("Dịch vụ thanh toán trả phản hồi JSON không hợp lệ.", 502);
      const { data } = result;
      switch (data) {
        case "PAID":
          title = "Thanh toán thành công";
          message = "Vé của bạn đã được xác nhận. Thông tin vé sẽ được gửi đến email bạn đã cung cấp.";
          paid = true;
          canOpenCheckout = false;
          break;
        case "PENDING":
          // Booking chỉ trả PENDING sau khi xác thực kết quả thành công từ VNPay.
          title = "Đang xác nhận vé";
          message = query.callbackError === "not_recorded"
            ? "VNPay báo thanh toán thành công nhưng dịch vụ đặt vé chưa ghi nhận kết quả. Hãy kiểm tra lại sau, tránh thanh toán lần nữa."
            : "VNPay đã ghi nhận thanh toán. Vui lòng kiểm tra lại sau và không thanh toán lại.";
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
          message = `VNPay báo giao dịch không thành công (mã phản hồi ${parameters.get("vnp_ResponseCode")}). Có thể thử lại nếu đơn vé vẫn còn hạn thanh toán.`;
          break;
        case "INVALID":
          title = "Kết quả VNPay không hợp lệ";
          message = "Dịch vụ thanh toán không xác minh được phản hồi VNPay cho đơn này. Hãy mở lại kết quả từ trang VNPay.";
          break;
        default:
          throw new ApiError("Dịch vụ thanh toán trả trạng thái giao dịch không hợp lệ.", 502);
      }
    } catch (error) {
      title = "Chưa kiểm tra được kết quả";
      message = springPageError(error);
      canCheckAgain = true;
      canOpenCheckout = false;
    }
  }

  return <div className="mx-auto w-full max-w-lg px-4 py-12">
    <section className="rounded-2xl border border-brand-border bg-white p-6 shadow-sm sm:p-8">
      <header className={paid ? "text-center" : undefined}>
        {paid && <FiCheckCircle aria-hidden="true" className="mx-auto mb-4 h-12 w-12 text-emerald-700" />}
        <h1 className="text-2xl font-bold">{title}</h1>
        <p role={paid ? undefined : "status"} className="mt-2 text-slate-600">{message}</p>
      </header>
      {paid && <dl className="mt-6 space-y-3 rounded-lg bg-slate-50 p-4 text-sm">
        <div className="flex flex-wrap justify-between gap-2">
          <dt className="text-slate-600">Mã giao dịch VNPay</dt>
          <dd className="font-semibold tabular-nums">{parameters.get("vnp_TransactionNo")}</dd>
        </div>
        <div className="flex flex-wrap justify-between gap-2">
          <dt className="text-slate-600">Số tiền đã thanh toán</dt>
          <dd className="font-semibold tabular-nums">{formatPrice(Number(parameters.get("vnp_Amount")) / 100)}</dd>
        </div>
      </dl>}
      {canCheckAgain && <form action="/success" method="get" className="mt-5">
        {Array.from(parameters, ([name, value], index) =>
          <input key={index} type="hidden" name={name} value={value} />,
        )}
        <button type="submit" className="rounded-lg bg-brand-primary px-4 py-2 font-semibold text-white hover:bg-brand-dark">
          Kiểm tra lại
        </button>
      </form>}
      <div className={`mt-5 flex flex-wrap items-center gap-4 ${paid ? "justify-center" : ""}`}>
        {paid && <Link href="/lookup" className="rounded-lg bg-brand-primary px-4 py-2 font-semibold text-white hover:bg-brand-dark">Tra cứu vé</Link>}
        <Link href={canOpenCheckout ? "/payment" : "/"}
          className="font-semibold text-brand-primary hover:underline">
          {canOpenCheckout ? "Đến trang thanh toán" : "Về trang chủ"}
        </Link>
      </div>
    </section>
  </div>;
}
