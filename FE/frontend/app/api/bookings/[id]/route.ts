import { ApiError } from "@/lib/api-client";
import { apiSession } from "@/lib/session";
import { spring, springError } from "@/lib/spring";

export async function DELETE(_request: Request, { params }: RouteContext<"/api/bookings/[id]">) {
  try {
    const { id } = await params;
    if (!/^[1-9][0-9]{0,17}$/.test(id)) throw new ApiError("Mã đơn không hợp lệ.", 400);
    const session = await apiSession(["CLIENT"]);
    await spring("booking", `/api/v1/customer/orders/${id}`, { method: "DELETE" }, session.token);
    return Response.json({ success: true });
  } catch (error) { return springError(error); }
}
