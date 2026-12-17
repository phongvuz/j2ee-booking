import { NextRequest, NextResponse } from "next/server";
import { ApiError, buildQuery } from "@/lib/api-client";
import { authErrorMessage, safeAuthReturnTo } from "@/lib/auth-navigation";
import { appOrigin, cookieOptions, oauthCookie, setSession, type Tokens } from "@/lib/session";
import { spring } from "@/lib/spring";

export async function GET(request: NextRequest) {
  const params = request.nextUrl.searchParams;
  let destination = "/";
  let response: NextResponse;
  const providerError = params.get("error");
  let authError = providerError && authErrorMessage(providerError) ? providerError : providerError ? "google" : "invalid_login_context";
  try {
    const { verifier, next } = JSON.parse(request.cookies.get(oauthCookie)?.value ?? "{}");
    destination = safeAuthReturnTo(next) ?? "/";
    const code = params.get("code");
    if (params.has("error") || !code || code.length > 128 || typeof verifier !== "string") throw new Error("OAuth callback incomplete");
    const tokens = await spring<Tokens>("auth", "/api/auth/google/exchange",
      { method: "POST", body: JSON.stringify({ code, codeVerifier: verifier }) });
    if (destination === "/" && tokens.user.role !== "CLIENT") destination = tokens.user.role === "ADMIN" ? "/admin" : "/admin/orders";
    response = setSession(NextResponse.redirect(new URL(destination, appOrigin()), 303), tokens);
  } catch (error) {
    if (error instanceof ApiError) authError = (error.status ?? 500) >= 500 ? "google_exchange_failed" : "google_code_invalid";
    response = NextResponse.redirect(new URL(`/?${buildQuery({ auth: "login", authError, next: destination })}`, appOrigin()), 303);
  }
  response.cookies.set(oauthCookie, "", { ...cookieOptions(), maxAge: 0 });
  response.headers.set("Cache-Control", "no-store");
  response.headers.set("Referrer-Policy", "no-referrer");
  return response;
}
