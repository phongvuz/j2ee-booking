import { requestBookingPayment } from "@/lib/vnpay-server";

export async function GET(request: Request) {
  const fields = new URLSearchParams(
    [...new URL(request.url).searchParams].filter(([name]) => name.startsWith("vnp_")),
  );
  const query = fields.toString();
  const hasCallback = fields.has("vnp_SecureHash") && query.length < 8192;

  if (hasCallback && fields.get("vnp_ResponseCode") === "00" && fields.get("vnp_TransactionStatus") === "00") {
    try {
      await requestBookingPayment("/return", { method: "POST", body: fields });
    } catch {
      // Giữ phản hồi đã ký để khách kiểm tra lại khi Booking hoạt động trở lại.
    }
  }

  return new Response(null, {
    status: 303,
    headers: {
      Location: hasCallback ? `/success/result?${query}` : "/success/result",
      "Cache-Control": "no-store",
      "Referrer-Policy": "no-referrer",
    },
  });
}
