"use client";

import { FaSpinner } from "react-icons/fa";
import { FiAlertTriangle } from "react-icons/fi";
import { useRef, useState } from "react";
import { ApiError, getErrorMessage, requestJson } from "@/lib/api-client";

export default function LoginForm({ onSuccess, onRegister, variant = "customer" }: {
  onSuccess: (redirectTo: string) => void;
  onRegister?: () => void;
  variant?: "customer" | "admin";
}) {
  const isAdmin = variant === "admin";
  const [showPassword, setShowPassword] = useState(false);
  const [identifier, setIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [isPending, setIsPending] = useState(false);
  const submitting = useRef(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (submitting.current) return;
    setError("");

    if (!identifier.trim()) { setError("Nhập tên tài khoản hoặc email."); return; }
    if (!password) { setError("Nhập mật khẩu."); return; }

    submitting.current = true;
    setIsPending(true);
    let navigationStarted = false;

    try {
      const data = await requestJson<{ redirectTo: string }>("/api/auth/login", {
        method: "POST",
        credentials: "same-origin",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ identifier: identifier.trim(), password, audience: variant }),
      });
      if (typeof data.redirectTo !== "string") throw new ApiError("Máy chủ không trả đường dẫn sau khi đăng nhập.", 502);
      onSuccess(data.redirectTo);
      navigationStarted = true;
    } catch (error) {
      setError(getErrorMessage(error));
    } finally {
      // Keep the form locked until the authenticated destination replaces this page.
      if (!navigationStarted) {
        submitting.current = false;
        setIsPending(false);
      }
    }
  };

  return (
    <form onSubmit={handleSubmit} aria-busy={isPending} className={`${isAdmin ? "mt-8" : "mt-4"} space-y-5`}>
      {error && (
        <div role="alert" className="bg-red-50 border border-red-200 text-red-600 text-sm px-4 py-3 rounded-xl flex items-center gap-2">
          <span><FiAlertTriangle aria-hidden="true" className="inline-block shrink-0 align-middle" /></span>
          <span className="whitespace-pre-line">{error}</span>
        </div>
      )}

      <div>
        <label htmlFor="login-identifier" className="block text-sm font-semibold text-gray-700 mb-1">
          Tên tài khoản hoặc email
        </label>
        <input
          id="login-identifier"
          name="identifier"
          autoComplete="username"
          maxLength={254}
          type="text"
          required
          disabled={isPending}
          value={identifier}
          onChange={(e) => setIdentifier(e.target.value)}
          className="w-full px-4 py-3 border border-gray-200 rounded-xl focus:ring-2 focus:ring-brand-primary focus:border-transparent outline-none transition bg-gray-50/50 focus:bg-white text-gray-800 text-sm"
        />
      </div>

      <div>
        <div className="flex justify-between items-center mb-1">
          <label htmlFor="login-password" className="block text-sm font-semibold text-gray-700">
            Mật khẩu
          </label>
        </div>
        <div className="relative">
          <input
            id="login-password"
            name="password"
            autoComplete="current-password"
            maxLength={72}
            type={showPassword ? "text" : "password"}
            required
            disabled={isPending}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="Nhập mật khẩu"
            className="w-full px-4 py-3 border border-gray-200 rounded-xl focus:ring-2 focus:ring-brand-primary focus:border-transparent outline-none transition bg-gray-50/50 focus:bg-white text-gray-800 pr-12 text-sm"
          />
          <button
            type="button"
            onClick={() => setShowPassword(!showPassword)}
            className="absolute right-3 top-1/2 -translate-y-1/2 text-xs font-semibold text-gray-400 hover:text-gray-600 cursor-pointer"
          >
            {showPassword ? "Ẩn" : "Hiện"}
          </button>
        </div>
      </div>

      <button
        type="submit"
        disabled={isPending}
        className="w-full bg-brand-primary hover:bg-brand-dark disabled:bg-orange-300 text-white font-bold py-3.5 px-4 rounded-xl transition duration-200 flex items-center justify-center gap-2 shadow-md cursor-pointer disabled:cursor-not-allowed text-sm"
      >
        {isPending ? (
          <>
            <FaSpinner aria-hidden="true" className="animate-spin h-5 w-5 text-white" />
            <span>Đang đăng nhập...</span>
          </>
        ) : (
          "Đăng nhập"
        )}
      </button>

      {!isAdmin && onRegister && <div className="text-center text-sm text-gray-500 pt-2 border-t">
        Chưa có tài khoản?{" "}
        <button
          type="button"
          onClick={onRegister}
          disabled={isPending}
          className="cursor-pointer font-bold text-brand-primary hover:underline"
        >
          Đăng ký ngay
        </button>
      </div>}
      
    </form>
  );
}
