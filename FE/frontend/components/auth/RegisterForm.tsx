"use client";

import { useState } from "react";
import { getErrorMessage, requestJson } from "@/lib/api-client";

const fieldClass = "mt-1 block w-full rounded-xl border border-slate-300 px-4 py-2";

export default function RegisterForm({ onLogin, onSuccess }: { onLogin: () => void; onSuccess: (redirectTo: string) => void }) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  return <form className="mt-6 space-y-4" onSubmit={async (event) => {
    event.preventDefault();
    if (pending) return;
    const { username, fullName, email, password, confirm } = Object.fromEntries(new FormData(event.currentTarget));
    setError("");
    if (password !== confirm) { setError("Mật khẩu xác nhận không trùng khớp."); return; }
    setPending(true);
    try {
      const result = await requestJson<{ redirectTo: string }>("/api/auth/register", {
        method: "POST", body: JSON.stringify({ username, fullName, email, password }),
      });
      onSuccess(result.redirectTo);
    } catch (error) { setError(getErrorMessage(error)); setPending(false); }
  }}>
    <fieldset disabled={pending} className="space-y-4">
      <label className="block text-sm font-semibold">Tên tài khoản
        <input name="username" required minLength={3} maxLength={50} autoComplete="username" className={fieldClass} />
      </label>
      <label className="block text-sm font-semibold">Họ và tên
        <input name="fullName" required maxLength={150} autoComplete="name" className={fieldClass} />
      </label>
      <label className="block text-sm font-semibold">Email
        <input name="email" type="email" required maxLength={254} autoComplete="email" className={fieldClass} />
      </label>
      <label className="block text-sm font-semibold">Mật khẩu
        <input name="password" type="password" required minLength={12} maxLength={72} autoComplete="new-password" className={fieldClass} />
      </label>
      <label className="block text-sm font-semibold">Nhập lại mật khẩu
        <input name="confirm" type="password" required minLength={12} maxLength={72} autoComplete="new-password" className={fieldClass} />
      </label>
      <p className="text-xs text-slate-600">Mật khẩu tối thiểu 12 ký tự, tối đa 72 byte UTF-8.</p>
      {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
      <button className="w-full rounded-xl bg-brand-primary py-3 font-bold text-white disabled:opacity-60">{pending ? "Đang đăng ký…" : "Đăng ký"}</button>
      <button type="button" onClick={onLogin} className="w-full text-sm font-semibold text-brand-primary">Đã có tài khoản? Đăng nhập</button>
    </fieldset>
  </form>;
}
