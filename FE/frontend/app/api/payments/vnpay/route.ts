import { z } from "zod";
import { isSameOriginRequest } from "@/lib/request-origin";
import { requestBookingPayment } from "@/lib/vnpay-server";
import { springError } from "@/lib/spring";

const sandboxOrigins = new Set(["https://sandbox.vnpaytest.vn", "https://sandbox.vnpayment.vn"]);

const checkoutInput = z.object({
  pnr: z.string({ error: "Nhập mã đặt chỗ." }).trim().min(1, "Nhập mã đặt chỗ.").max(30, "Mã đặt chỗ tối đa 30 ký tự."),
  phone: z.string({ error: "Nhập số điện thoại." }).trim().regex(/^(0|\+84)\d{9}$/, "Số điện thoại phải bắt đầu bằng 0 hoặc +84, theo sau là 9 chữ số."),
  email: z.email("Email không hợp lệ.").max(254, "Email tối đa 254 ký tự.").optional(),
}).strict();

export async function POST(request: Request) {
  if (!isSameOriginRequest(request)) {
    return Response.json({ message: "Nguồn yêu cầu không hợp lệ." }, { status: 403 });
  }

  const parsed = checkoutInput.safeParse(await request.json().catch(() => null));
  if (!parsed.success) {
    return Response.json({ message: "Thông tin thanh toán không hợp lệ.", errors: parsed.error.issues }, { status: 400 });
  }

  try {
    const response = await requestBookingPayment("", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(parsed.data),
    });
    const result = await response.json().catch(() => null);
    const headers = new Headers({ "Cache-Control": "no-store" });
    const retryAfter = response.headers.get("Retry-After");
    if (retryAfter) headers.set("Retry-After", retryAfter);
    if (!response.ok) {
      const message = typeof result?.message === "string" && response.status < 500 ? result.message :
        response.status === 503 && result?.message === "Chưa cấu hình VNPay Sandbox." ? result.message :
        `Dịch vụ thanh toán trả lỗi HTTP ${response.status}.`;
      return Response.json({ message, errors: response.status < 500 ? result?.errors ?? result?.details : undefined }, { status: response.status, headers });
    }

    // Trình duyệt chỉ được rời trang tới đúng cổng VNPay Sandbox.
    const paymentUrl = typeof result?.data?.paymentUrl === "string" ? URL.parse(result.data.paymentUrl) : null;
    if (!paymentUrl || response.status !== 201 || !sandboxOrigins.has(paymentUrl.origin)
        || paymentUrl.pathname !== "/paymentv2/vpcpay.html" || paymentUrl.username || paymentUrl.password) {
      return Response.json({ message: result === null ? "Dịch vụ thanh toán trả phản hồi JSON không hợp lệ."
        : "Dịch vụ thanh toán trả đường dẫn VNPay không hợp lệ." }, { status: 502, headers });
    }
    return Response.json({ data: { paymentUrl: paymentUrl.href } }, { status: 201, headers });
  } catch (error) {
    return springError(error);
  }
}
