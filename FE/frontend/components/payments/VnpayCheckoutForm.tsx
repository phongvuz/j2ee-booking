"use client";

import { useState, type FormEvent } from "react";
import { getErrorMessage, requestJson } from "@/lib/api-client";

const inputClass = "mt-1 w-full rounded-lg border border-slate-300 px-3 py-2 focus-visible:outline-2 focus-visible:outline-brand-primary";

export async function openVnpayCheckout(pnr: string, phone: string, email?: string) {
  const result = await requestJson<{ data: { paymentUrl: string } }>("/api/payments/vnpay", {
    method: "POST",
    body: JSON.stringify({ pnr, phone, email }),
  });
  window.location.assign(result.data.paymentUrl);
}

export default function VnpayCheckoutForm({ defaults }: { defaults?: { pnr?: string; phone?: string; email?: string } }) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");

  async function pay(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;

    const fields = new FormData(event.currentTarget);
    const pnr = String(fields.get("pnr")).trim();
    const phone = String(fields.get("phone")).trim();
    const email = String(fields.get("email")).trim();
    setError("");
    setPending(true);

    try {
      await openVnpayCheckout(pnr, phone, email || undefined);
    } catch (failure) {
      setError(getErrorMessage(failure));
      setPending(false);
    }
  }

  return <form method="post" onSubmit={pay} aria-busy={pending} className="mt-6">
    <fieldset disabled={pending} className="space-y-4">
      <label className="block text-sm font-semibold">Mã đặt chỗ
        <input name="pnr" defaultValue={defaults?.pnr} required maxLength={30} autoComplete="off" className={inputClass} />
      </label>
      <label className="block text-sm font-semibold">Số điện thoại đặt vé
        <input name="phone" defaultValue={defaults?.phone} type="tel" required maxLength={12} autoComplete="tel" className={inputClass} />
      </label>
      <label className="block text-sm font-semibold">Email nhận vé
        <input name="email" defaultValue={defaults?.email} type="email" maxLength={254} autoComplete="email"
          aria-describedby="vnpay-email-note" className={inputClass} />
      </label>
      <p id="vnpay-email-note" className="text-sm text-slate-600">Có thể bỏ trống nếu đơn đã có email.</p>
      {error && <p role="alert" className="whitespace-pre-line text-sm text-red-700">{error}</p>}
      <button type="submit" className="w-full rounded-lg bg-brand-primary px-4 py-3 font-semibold text-white hover:bg-brand-dark disabled:opacity-60">
        {pending ? "Đang mở VNPay…" : "Thanh toán ngay"}
      </button>
    </fieldset>
  </form>;
}
