import { ApiError } from "@/lib/api-client";
import { publicTrips } from "@/lib/booking-api";
import { apiSession } from "@/lib/session";
import { springError } from "@/lib/spring";

export async function GET(request: Request) {
  try {
    await apiSession(["ADMIN", "STAFF"]);
    const rawPage = new URL(request.url).searchParams.get("page") ?? "1";
    const page = Number(rawPage);
    if (!/^[1-9]\d*$/.test(rawPage) || page > 100000) throw new ApiError("Số trang danh sách chuyến không hợp lệ.", 400);
    return Response.json({ data: await publicTrips({ page }, 30) }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) {
    return springError(error);
  }
}
