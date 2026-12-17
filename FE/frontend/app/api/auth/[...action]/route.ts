import { NextRequest, NextResponse } from "next/server";
import { z } from "zod";
import { ApiError, buildQuery } from "@/lib/api-client";
import { safeAuthReturnTo } from "@/lib/auth-navigation";
import { apiSession, appOrigin, clearSession, cookieOptions, makeVerifier, oauthCookie, refreshCookie, setSession, type Tokens } from "@/lib/session";
import { spring, springError } from "@/lib/spring";

type Context = RouteContext<"/api/auth/[...action]">;
const password = z.string({ error: "Nhập mật khẩu." }).min(1, "Nhập mật khẩu.").max(72, "Mật khẩu tối đa 72 ký tự.");

export async function GET(request: NextRequest, { params }: Context) {
  try {
    const action = (await params).action.join("/");
    if (action === "providers") return Response.json(await spring("auth", "/api/auth/providers"));
    if (action !== "google/start") throw new ApiError("Không tìm thấy chức năng xác thực này.", 404);
    const next = safeAuthReturnTo(request.nextUrl.searchParams.get("next")) ?? "/";
    const providers = await spring<{ google: boolean }>("auth", "/api/auth/providers").catch((error) => {
      if (!(error instanceof ApiError)) throw error;
      return null;
    });
    if (!providers?.google) {
      const query = buildQuery({ auth: "login", authError: providers ? "unavailable" : "google_unavailable", next });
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
    if (action !== "login" && action !== "register") throw new ApiError("Không tìm thấy chức năng xác thực này.", 404);
    const parsed = action === "login"
      ? z.object({ identifier: z.string({ error: "Nhập tên tài khoản hoặc email." }).trim().min(1, "Nhập tên tài khoản hoặc email.").max(254, "Tên tài khoản hoặc email tối đa 254 ký tự."),
        password, audience: z.enum(["admin", "customer"], "Khu vực đăng nhập không hợp lệ.").optional() }).safeParse(body)
      : z.object({
        username: z.string({ error: "Nhập tên tài khoản." }).regex(/^[A-Za-z0-9][A-Za-z0-9._-]{2,49}$/, "Tên tài khoản cần 3–50 ký tự, bắt đầu bằng chữ hoặc số. Dùng chữ không dấu, số, dấu chấm, gạch dưới hoặc gạch ngang."),
        email: z.email("Email không hợp lệ."),
        fullName: z.string({ error: "Nhập họ tên." }).trim().min(1, "Nhập họ tên.").max(150, "Họ tên tối đa 150 ký tự."),
        password,
      }).safeParse(body);
    if (!parsed.success) throw new ApiError("Thông tin tài khoản không hợp lệ.", 400, parsed.error.issues);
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
