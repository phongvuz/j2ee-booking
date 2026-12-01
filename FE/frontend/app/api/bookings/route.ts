import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import { ApiError, buildQuery } from "@/lib/api-client";
import { orderCard, type SpringOrder } from "@/lib/booking-api";
import { currentSession, refreshCookie } from "@/lib/session";
import { spring, springError } from "@/lib/spring";

const input = z.object({
  tripId: z.number().int().positive().max(2147483647),
  seats: z.array(z.string().regex(/^[12][ABC][1-9][0-9]?$/)).min(1).max(5),
  fullName: z.string().trim().min(1).max(150),
  phone: z.string().trim().regex(/^(0|\+84)[0-9]{9}$/),
  email: z.email().max(254),
});

export async function GET(request: NextRequest) {
  try {
    const { searchParams } = request.nextUrl;
    const pnr = searchParams.get("pnr")?.trim();
    const phone = searchParams.get("phone")?.trim();
    if (!pnr || pnr.length > 30 || !phone || phone.length > 12) throw new ApiError("Nhập mã đặt chỗ và số điện thoại.", 400);
    const order = await spring<SpringOrder>("booking", `/api/v1/orders/search?${buildQuery({ pnr, phone })}`);
    return Response.json({ success: true, data: [orderCard(order)] }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) { return springError(error); }
}

export async function POST(request: NextRequest) {
  try {
    const fields = input.safeParse(await request.json().catch(() => null));
    if (!fields.success) throw new ApiError("Kiểm tra ghế và thông tin hành khách.", 400);
    const { tripId, seats, fullName, phone, email } = fields.data;
    const holdOwnerToken = request.cookies.get(`nomad_hold_${tripId}`)?.value;
    if (!holdOwnerToken) throw new ApiError("Vui lòng chọn ghế trước khi đặt.", 409);
    const session = await currentSession();
    if (!session && request.cookies.has(refreshCookie)) throw new ApiError("Phiên đăng nhập hết hạn. Vui lòng tải lại trang hoặc đăng nhập lại.", 401);
    if (session && session.user.role !== "CLIENT") throw new ApiError("Dùng màn hình bán vé tại quầy cho tài khoản vận hành.", 403);
    const order = await spring<SpringOrder>("booking", "/api/v1/orders", {
      method: "POST", body: JSON.stringify({ tripId, seats, holdOwnerToken, requireHold: true,
        customerName: fullName, customerPhone: phone, customerEmail: email }),
    }, session?.token);
    return NextResponse.json({ success: true, data: { pnr: order.pnrCode, totalPrice: order.totalPrice, expiresAt: order.expiresAt } },
      { status: 201, headers: { "Cache-Control": "no-store" } });
  } catch (error) { return springError(error); }
}
