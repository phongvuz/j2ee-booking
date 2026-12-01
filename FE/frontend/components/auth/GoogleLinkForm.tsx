"use client";

import { useState } from "react";
import { getErrorMessage, requestJson } from "@/lib/api-client";

export default function GoogleLinkForm() {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  return <form className="space-y-3" onSubmit={async (event) => {
    event.preventDefault();
    const password = new FormData(event.currentTarget).get("password");
    setPending(true);
    setError("");
    try {
      const { authorizationUrl } = await requestJson<{ authorizationUrl: string }>("/api/auth/google/link",
        { method: "POST", body: JSON.stringify({ password }) });
      window.location.assign(authorizationUrl);
    } catch (error) { setError(getErrorMessage(error)); setPending(false); }
  }}>
    <label className="block">Mật khẩu hiện tại
      <input name="password" type="password" autoComplete="current-password" maxLength={72} required
        className="ml-3 rounded border border-slate-300 px-3 py-2" />
    </label>
    <button disabled={pending} className="rounded bg-brand-primary px-4 py-2 text-white disabled:opacity-60">Liên kết với Google</button>
    {error && <p role="alert" className="text-red-700">{error}</p>}
  </form>;
}
