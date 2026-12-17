import { redirect } from "next/navigation";
import { authErrorMessage, safeAuthReturnTo } from "@/lib/auth-navigation";

export const metadata = {
  title: "Đăng nhập | Nhà xe Sài Gòn",
  description: "Đăng nhập hệ thống đặt vé xe Nhà xe Sài Gòn",
};

export default async function LoginPage({ searchParams }: {
  searchParams: Promise<{ next?: string | string[]; authError?: string }>;
}) {
  const { next, authError } = await searchParams;
  const returnTo = safeAuthReturnTo(typeof next === "string" ? next : null);
  const admin = returnTo === "/admin" || returnTo?.startsWith("/admin/");
  const params = new URLSearchParams();
  if (returnTo) params.set("next", returnTo);
  if (authError && authErrorMessage(authError)) params.set("authError", authError);
  if (!admin) params.set("auth", "login");
  redirect(`${admin ? "/admin/login" : "/"}?${params}`);
}
