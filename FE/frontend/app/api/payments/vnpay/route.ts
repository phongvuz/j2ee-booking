import { z } from "zod";
import { isSameOriginRequest } from "@/lib/request-origin";
import { requestBookingPayment } from "@/lib/vnpay-server";

const sandboxOrigins = new Set(["https://sandbox.vnpaytest.vn", "https://sandbox.vnpayment.vn"]);

const checkoutInput = z.object({
  pnr: z.string().trim().min(1).max(30),
  phone: z.string().trim().regex(/^(0|\+84)\d{9}$/),
  email: z.email().max(254).optional(),
}).strict();

export async function POST(request: Request) {
  if (!isSameOriginRequest(request)) {
    return Response.json({ message: "Nguồn yêu cầu không hợp lệ." }, { status: 403 });
  }

  const parsed = checkoutInput.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return Response.json({ message: "Kiểm tra mã đặt chỗ, số điện thoại và email." }, { status: 400 });
  }

  try {
    const response = await requestBookingPayment("", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(parsed.data),
    });
    const result = await response.json();
    const headers = new Headers({ "Cache-Control": "no-store" });
    const retryAfter = response.headers.get("Retry-After");
    if (retryAfter) headers.set("Retry-After", retryAfter);
    if (!response.ok) {
      const message = typeof result.message === "string" ? result.message : "Không thể mở thanh toán.";
      return Response.json({ message }, { status: response.status, headers });
    }

    // Trình duyệt chỉ được rời trang tới đúng cổng VNPay Sandbox.
    const paymentUrl = new URL(result.data.paymentUrl);
    if (response.status !== 201 || !sandboxOrigins.has(paymentUrl.origin)
        || paymentUrl.pathname !== "/paymentv2/vpcpay.html" || paymentUrl.username || paymentUrl.password) {
      throw new Error("Booking trả URL thanh toán không hợp lệ.");
    }
    return Response.json({ data: { paymentUrl: paymentUrl.href } }, { status: 201, headers });
  } catch {
    return Response.json({ message: "Không thể kết nối dịch vụ thanh toán. Vui lòng thử lại." }, { status: 502 });
  }
}
