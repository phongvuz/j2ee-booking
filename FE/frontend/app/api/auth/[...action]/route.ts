import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import { ApiError, buildQuery } from "@/lib/api-client";
import { safeAuthReturnTo } from "@/lib/auth-navigation";
import { apiSession, appOrigin, clearSession, cookieOptions, makeVerifier, oauthCookie, refreshCookie, setSession, type Tokens } from "@/lib/session";
import { spring, springError } from "@/lib/spring";

type Context = RouteContext<"/api/auth/[...action]">;
const password = z.string().min(1).max(72);

export async function GET(request: NextRequest, { params }: Context) {
  try {
    const action = (await params).action.join("/");
    if (action === "providers") return Response.json(await spring("auth", "/api/auth/providers"));
    if (action !== "google/start") return new Response(null, { status: 404 });
    const next = safeAuthReturnTo(request.nextUrl.searchParams.get("next")) ?? "/";
    const providers = await spring<{ google: boolean }>("auth", "/api/auth/providers").catch(() => null);
    if (!providers?.google) {
      const query = buildQuery({ auth: "login", authError: "unavailable", next });
      return NextResponse.redirect(new URL(`/?${query}`, appOrigin()), { headers: { "Cache-Control": "no-store" } });
    }
    const { verifier, challenge } = makeVerifier();
    const publicAuth = process.env.AUTH_PUBLIC_URL ?? "http://localhost:8090";
    const response = NextResponse.redirect(new URL(`/api/auth/google/start?${buildQuery({ codeChallenge: challenge })}`, publicAuth));
    response.cookies.set(oauthCookie, JSON.stringify({ verifier, next }), { ...cookieOptions(), maxAge: 300 });
    response.headers.set("Cache-Control", "no-store");
    return response;
  } catch (error) { return springError(error); }
}

export async function POST(request: NextRequest, { params }: Context) {
  try {
    const action = (await params).action.join("/");
    if (action === "logout") {
      const refreshToken = request.cookies.get(refreshCookie)?.value;
      if (refreshToken) await spring("auth", "/api/auth/logout", { method: "POST", body: JSON.stringify({ refreshToken }) });
      return clearSession(NextResponse.json({ success: true }));
    }
    const body = await request.json().catch(() => null);
    if (action === "google/link") {
      const session = await apiSession(["CLIENT", "STAFF", "ADMIN"]);
      const parsed = z.object({ password }).safeParse(body);
      if (!parsed.success) throw new ApiError("Nhập mật khẩu hiện tại.", 400);
      const { verifier, challenge } = makeVerifier();
      const result = await spring<{ authorizationUrl: string }>("auth", "/api/auth/google/link/start",
        { method: "POST", body: JSON.stringify({ password: parsed.data.password, codeChallenge: challenge }) }, session.token);
      const response = NextResponse.json(result);
      response.cookies.set(oauthCookie, JSON.stringify({ verifier, next: "/profile" }), { ...cookieOptions(), maxAge: 300 });
      response.headers.set("Cache-Control", "no-store");
      return response;
    }
    if (action !== "login" && action !== "register") return new Response(null, { status: 404 });
    const parsed = action === "login"
      ? z.object({ identifier: z.string().trim().min(1).max(254), password, audience: z.enum(["admin", "customer"]).optional() }).safeParse(body)
      : z.object({ username: z.string().regex(/^[A-Za-z0-9][A-Za-z0-9._-]{2,49}$/), email: z.email(), fullName: z.string().trim().min(1).max(150), password }).safeParse(body);
    if (!parsed.success) throw new ApiError("Kiểm tra thông tin tài khoản và mật khẩu.", 400);
    const data = parsed.data;
    const input = "identifier" in data ? { username: data.identifier, password: data.password } : data;
    const tokens = await spring<Tokens>("auth", `/api/auth/${action}`, { method: "POST", body: JSON.stringify(input) });
    if ("audience" in data && data.audience === "admin" && tokens.user.role === "CLIENT") {
      await spring("auth", "/api/auth/logout", { method: "POST", body: JSON.stringify({ refreshToken: tokens.refreshToken }) });
      throw new ApiError("Tài khoản không có quyền vào khu vực vận hành.", 403);
    }
    const redirectTo = tokens.user.role === "ADMIN" ? "/admin" : tokens.user.role === "STAFF" ? "/admin/orders" : "/";
    return setSession(NextResponse.json({ success: true, redirectTo }, { status: action === "register" ? 201 : 200 }), tokens);
  } catch (error) { return springError(error); }
}
