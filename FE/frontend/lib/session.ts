import { createHash, randomBytes } from "node:crypto";
import { cache } from "react";
import { cookies } from "next/headers";
import { redirect } from "next/navigation";
import type { NextResponse } from "next/server";
import { ApiError, buildQuery } from "@/lib/api-client";
import { spring } from "@/lib/spring";

export type Role = "ADMIN" | "STAFF" | "CLIENT";
export type Account = {
  id: number; username: string; fullName: string | null; email: string | null;
  role: Role; status: "ACTIVE" | "BLOCKED"; googleLinked: boolean; passwordLoginEnabled: boolean;
  createdAt: string;
};
export type Tokens = { accessToken: string; refreshToken: string; expiresIn: number; user: Account };
const accessCookie = "nomad_access";
export const refreshCookie = "nomad_refresh";
export const oauthCookie = "nomad_oauth";
export const appOrigin = () => new URL(process.env.APP_ORIGIN ?? "http://localhost:3000").origin;
export const cookieOptions = () => ({ httpOnly: true, sameSite: "lax" as const, path: "/", secure: appOrigin().startsWith("https:") });

export function setSession(response: NextResponse, tokens: Tokens) {
  response.cookies.set(accessCookie, tokens.accessToken, { ...cookieOptions(), maxAge: tokens.expiresIn });
  response.cookies.set(refreshCookie, tokens.refreshToken, { ...cookieOptions(), maxAge: 30 * 24 * 60 * 60 });
  response.headers.set("Cache-Control", "no-store");
  return response;
}

export function clearSession(response: NextResponse) {
  for (const name of [accessCookie, refreshCookie]) response.cookies.set(name, "", { ...cookieOptions(), maxAge: 0 });
  response.headers.set("Cache-Control", "no-store");
  return response;
}

export const currentSession = cache(async () => {
  const token = (await cookies()).get(accessCookie)?.value;
  if (!token) return null;
  try {
    const user = await spring<Account>("auth", "/api/auth/me", {}, token);
    return { user, token };
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return null;
    throw error;
  }
});

export async function requireSession(next: string, roles?: Role[]) {
  const session = await currentSession();
  if (!session) {
    const route = (await cookies()).has(refreshCookie) ? "/auth/renew" : next.startsWith("/admin") ? "/admin/login" : "/login";
    redirect(`${route}?${buildQuery({ next, authError: route === "/auth/renew" ? undefined : "session_required" })}`);
  }
  if (roles && !roles.includes(session.user.role)) {
    throw new ApiError("Tài khoản của bạn không có quyền truy cập trang này.", 403);
  }
  return session;
}

export async function apiSession(roles: Role[]) {
  const session = await currentSession();
  if (!session) throw new ApiError("Vui lòng đăng nhập lại.", 401);
  if (!roles.includes(session.user.role)) throw new ApiError("Tài khoản không có quyền thực hiện.", 403);
  return session;
}

export function makeVerifier() {
  const verifier = randomBytes(32).toString("base64url");
  return { verifier, challenge: createHash("sha256").update(verifier).digest("base64url") };
}

const rotations = new Map<string, Promise<Tokens>>();
export function rotateSession(refreshToken: string) {
  const key = createHash("sha256").update(refreshToken).digest("hex");
  const active = rotations.get(key);
  if (active) return active;
  // ponytail: dedupe parallel renewals in one Next process. Share this lock before using multiple replicas.
  const rotation = spring<Tokens>("auth", "/api/auth/refresh", { method: "POST", body: JSON.stringify({ refreshToken }) });
  rotations.set(key, rotation);
  void rotation.finally(() => setTimeout(() => rotations.delete(key), 5000).unref()).catch(() => {});
  return rotation;
}
