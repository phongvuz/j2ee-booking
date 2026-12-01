import { NextRequest } from "next/server";
import { ApiError } from "@/lib/api-client";
import { dispatchOptions, manageBuses, manageEmployees, manageTrips } from "@/lib/admin-adapter";
import { apiSession } from "@/lib/session";
import { springError } from "@/lib/spring";

async function route(request: NextRequest, { params }: RouteContext<"/api/[...resource]">) {
  try {
    const [resource, ...path] = (await params).resource;
    const { searchParams } = request.nextUrl;
    const { token } = await apiSession(["ADMIN"]);
    let result;
    if (resource === "buses" && path.length <= 2) result = await manageBuses(request, searchParams, path, token);
    else if (resource === "employees" && path.length <= 2) result = await manageEmployees(request, searchParams, path, token);
    else if (resource === "trips" && path.length <= 1) result = await manageTrips(request, searchParams, path, token);
    else if (resource === "admin" && path.join("/") === "dispatch" && request.method === "GET") {
      result = { data: await dispatchOptions(searchParams, token) };
    } else throw new ApiError("Không tìm thấy API.", 404);
    return Response.json({ success: true, ...result }, { headers: { "Cache-Control": "no-store" } });
  } catch (error) { return springError(error); }
}

export { route as GET, route as POST, route as PUT, route as PATCH, route as DELETE };
