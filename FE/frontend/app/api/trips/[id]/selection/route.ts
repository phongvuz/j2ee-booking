import { randomUUID } from "node:crypto";
import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import { ApiError, buildQuery } from "@/lib/api-client";
import type { SeatState } from "@/lib/booking-api";
import { cookieOptions } from "@/lib/session";
import { spring, springError } from "@/lib/spring";

type Context = RouteContext<"/api/trips/[id]/selection">;
const input = z.object({
  seat: z.string({ error: "Thiếu mã ghế." }).regex(/^[12][ABC][1-9][0-9]?$/, "Mã ghế không đúng định dạng, ví dụ 1A1."),
  selected: z.boolean({ error: "Thiếu trạng thái chọn hoặc bỏ chọn ghế." }),
});

async function tripId(params: Context["params"]) {
  const { id } = await params;
  if (!/^[1-9][0-9]{0,9}$/.test(id) || Number(id) > 2147483647) throw new ApiError("ID chuyến không hợp lệ.", 400);
  return id;
}

export async function GET(request: NextRequest, { params }: Context) {
  try {
    const id = await tripId(params);
    const owner = request.cookies.get(`nomad_hold_${id}`)?.value;
    const data = await spring<SeatState[]>("trip", `/api/public/trips/${id}/availability?${buildQuery({ owner })}`);
    return Response.json({ success: true, data }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) { return springError(error); }
}

export async function POST(request: NextRequest, { params }: Context) {
  try {
    const id = await tripId(params);
    const fields = input.safeParse(await request.json().catch(() => null));
    if (!fields.success) throw new ApiError("Thông tin chọn ghế không hợp lệ.", 400, fields.error.issues);
    const { seat, selected } = fields.data;
    const name = `nomad_hold_${id}`;
    const priorOwner = request.cookies.get(name)?.value;
    if (!selected && !priorOwner) return Response.json({ success: true });
    const ownerToken = priorOwner ?? randomUUID();
    await spring("trip", `/api/trips/${id}/holds/${seat}`, {
      method: selected ? "PUT" : "DELETE", body: JSON.stringify({ ownerToken }),
    });
    const response = NextResponse.json({ success: true }, { headers: { "Cache-Control": "no-store" } });
    response.cookies.set(name, ownerToken, { ...cookieOptions(), maxAge: 900 });
    return response;
  } catch (error) { return springError(error); }
}
