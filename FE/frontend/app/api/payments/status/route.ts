import { apiError } from "@/lib/admin-api";
import { getPaymentStatus } from "@/services/paymentService";
import { canAccessBooking } from "@/lib/booking-access";

export async function GET(request: Request) {
  try {
    const pnr = new URL(request.url).searchParams.get("pnr")?.trim();
    if (!pnr || pnr.length > 191) return Response.json({ success: false, message: "Mã đặt chỗ không hợp lệ." }, { status: 400 });
    if (!await canAccessBooking(pnr)) return Response.json({ success: false, message: "Không tìm thấy mã đặt chỗ." }, { status: 404, headers: { "Cache-Control": "no-store" } });
    return Response.json({ success: true, data: await getPaymentStatus(pnr) }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    return apiError(error, "Không thể kiểm tra thanh toán.");
  }
}
