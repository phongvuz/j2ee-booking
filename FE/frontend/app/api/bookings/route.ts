import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import { ApiError, buildQuery } from "@/lib/api-client";
import { bookingStatus, lookupOrderCard, type SpringOrder, type SpringOrderLookup } from "@/lib/booking-api";
import { currentSession, refreshCookie, rotateSession, setSession, type Tokens } from "@/lib/session";
import { spring, springError } from "@/lib/spring";

const input = z.object({
  tripId: z.number({ error: "ID chuyến phải là số nguyên dương hợp lệ." }).int().min(1).max(2147483647),
  seats: z.array(z.string().regex(/^[12][ABC][1-9][0-9]?$/, "Mã ghế không đúng định dạng, ví dụ 1A1.")).min(1, "Chọn ít nhất một ghế.").max(5, "Mỗi lượt đặt tối đa 5 ghế."),
  fullName: z.string({ error: "Nhập họ tên hành khách." }).trim().min(1, "Nhập họ tên hành khách.").max(150, "Họ tên tối đa 150 ký tự."),
  phone: z.string({ error: "Nhập số điện thoại." }).trim().regex(/^(0|\+84)[0-9]{9}$/, "Số điện thoại phải bắt đầu bằng 0 hoặc +84, theo sau là 9 chữ số."),
  email: z.email("Email nhận vé không hợp lệ.").max(254, "Email tối đa 254 ký tự."),
  asGuest: z.boolean().optional(),
});

export async function GET(request: NextRequest) {
  try {
    const { searchParams } = request.nextUrl;
    const pnr = searchParams.get("pnr")?.trim();
    if (!pnr || pnr.length > 30) throw new ApiError("Nhập mã đặt chỗ hợp lệ.", 400);
    const session = await currentSession();
    const order = await spring<SpringOrderLookup>(
      "booking", `/api/v1/orders/search?${buildQuery({ pnr })}`, {}, session?.token,
    );
    const details = order.details ?? order.publicDetails;
    const result = details ? lookupOrderCard(order, details) : {
      pnr: order.pnrCode, status: bookingStatus(order.status),
    };
    return Response.json({ success: true, data: [result] }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    const response = springError(error);
    response.headers.set("Cache-Control", "no-store");
    return response;
  }
}

export async function POST(request: NextRequest) {
  let renewed: Tokens | undefined;
  try {
    const fields = input.safeParse(await request.json().catch(() => null));
    if (!fields.success) throw new ApiError("Thông tin đặt vé không hợp lệ.", 400, fields.error.issues);
    const { tripId, seats, fullName, phone, email, asGuest } = fields.data;
    const holdOwnerToken = request.cookies.get(`nomad_hold_${tripId}`)?.value;
    if (!holdOwnerToken) throw new ApiError("Vui lòng chọn ghế trước khi đặt.", 409);
    const session = await currentSession();
    const refreshToken = request.cookies.get(refreshCookie)?.value;
    if (!session && refreshToken && !asGuest) {
      try {
        renewed = await rotateSession(refreshToken);
      } catch (error) {
        if (!(error instanceof ApiError) || error.status !== 401) throw error;
        return NextResponse.json({ success: false,
          message: "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại hoặc tiếp tục với tư cách khách.",
          errors: ["BOOKING_SESSION_EXPIRED"],
        }, { status: 401, headers: { "Cache-Control": "no-store" } });
      }
    }
    const user = renewed?.user ?? session?.user;
    if (user && user.role !== "CLIENT") throw new ApiError("Dùng màn hình bán vé tại quầy cho tài khoản vận hành.", 403);
    const order = await spring<SpringOrder>("booking", "/api/v1/orders", {
      method: "POST", body: JSON.stringify({ tripId, seats, holdOwnerToken, requireHold: true,
        customerName: fullName, customerPhone: phone, customerEmail: email }),
    }, asGuest ? undefined : (renewed?.accessToken ?? session?.token));
    const response = NextResponse.json({ success: true, data: { pnr: order.pnrCode, totalPrice: order.totalPrice, expiresAt: order.expiresAt } },
      { status: 201, headers: { "Cache-Control": "no-store" } });
    return renewed ? setSession(response, renewed) : response;
  } catch (error) {
    const response = springError(error);
    return renewed ? setSession(new NextResponse(response.body, response), renewed) : response;
  }
}
