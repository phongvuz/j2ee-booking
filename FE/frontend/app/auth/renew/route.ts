import { NextRequest, NextResponse } from "next/server";
import { ApiError, buildQuery } from "@/lib/api-client";
import { safeAuthReturnTo } from "@/lib/auth-navigation";
import { appOrigin, clearSession, currentSession, refreshCookie, rotateSession, setSession } from "@/lib/session";
import { springError } from "@/lib/spring";

export async function GET(request: NextRequest) {
  const next = safeAuthReturnTo(request.nextUrl.searchParams.get("next")) ?? "/";
  const destination = NextResponse.redirect(new URL(next, appOrigin()), 303);
  try {
    if (await currentSession()) return destination;
    const token = request.cookies.get(refreshCookie)?.value;
    if (token) return setSession(destination, await rotateSession(token));
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401) return springError(error);
  }
  const login = next.startsWith("/admin") ? "/admin/login" : "/login";
  return clearSession(NextResponse.redirect(new URL(`${login}?${buildQuery({ next })}`, appOrigin()), 303));
}
