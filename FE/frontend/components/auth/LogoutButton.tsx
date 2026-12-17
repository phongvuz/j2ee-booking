"use client";

import { useRef, useState } from "react";
import { getErrorMessage, requestJson } from "@/lib/api-client";

type LogoutButtonProps = {
  className?: string;
  redirectTo?: "/" | "/admin/login";
  audience?: "admin" | "customer";
};

export default function LogoutButton({
  className = "font-medium text-brand-primary disabled:opacity-50",
  redirectTo = "/",
  audience = redirectTo === "/admin/login" ? "admin" : "customer",
}: LogoutButtonProps) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const submitting = useRef(false);
  async function logout() {
    if (submitting.current) return;
    submitting.current = true;
    setPending(true);
    setError("");
    try {
      await requestJson(`/api/auth/logout?audience=${audience}`, { method: "POST", credentials: "same-origin" });
      window.location.replace(redirectTo);
    } catch (error) {
      setError(getErrorMessage(error));
      submitting.current = false;
      setPending(false);
    }
  }
  return <div>
    <button type="button" onClick={logout} disabled={pending} aria-busy={pending} className={className}>{pending ? "Đang đăng xuất..." : "Đăng xuất"}</button>
    {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
  </div>;
}
