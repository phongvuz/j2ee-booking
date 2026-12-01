"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import { getErrorMessage, requestJson } from "@/lib/api-client";

export default function CancelBooking({ id }: { id: number }) {
  const router = useRouter();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  async function cancel() {
    if (!window.confirm("Hủy lượt đặt vé này?")) return;
    setPending(true);
    setError("");
    try {
      await requestJson(`/api/bookings/${id}`, { method: "DELETE" });
      router.refresh();
    } catch (error) { setError(getErrorMessage(error)); }
    finally { setPending(false); }
  }
  return <div className="mt-4">
    <button type="button" onClick={cancel} disabled={pending} className="text-sm font-semibold text-red-700 underline disabled:opacity-60">
      {pending ? "Đang hủy…" : "Hủy lượt đặt"}
    </button>
    {error && <p role="alert" className="mt-1 text-sm text-red-700">{error}</p>}
  </div>;
}
