"use client";

import { FiArrowRight } from "react-icons/fi";
import { useState, type FormEvent } from "react";
import { ApiError, getErrorMessage, requestJson } from "@/lib/api-client";
import Link from "next/link";
import { formatTripTime, formatPrice } from "@/lib/trip-display";
import type { OrderLookupResult } from "@/lib/booking-api";

const statusLabels = { CONFIRMED: "Đã thanh toán", PENDING: "Chờ thanh toán", CANCELLED: "Đã hủy" };
const statusStyles = {
  CONFIRMED: "bg-emerald-100 text-emerald-800",
  PENDING: "bg-amber-100 text-amber-800",
  CANCELLED: "bg-rose-100 text-rose-800",
};
const paymentLabels: Record<string, string> = { VNPAY: "VNPay", CASH: "Tiền mặt", BANK_TRANSFER: "Chuyển khoản", DEMO: "Thanh toán mẫu" };
const inputClass = "mt-1 w-full rounded-xl border border-gray-300 bg-gray-50 px-4 py-3 text-gray-900 focus-visible:outline-2 focus-visible:outline-brand-primary";

function detailTime(value: string | null) {
  const { departureTime, dateFormatted } = formatTripTime(value ?? "");
  return dateFormatted ? `${departureTime} · ${dateFormatted}` : "—";
}

function BookingCard({ booking }: { booking: OrderLookupResult }) {
  return (
    <article className="rounded-2xl border border-gray-200 bg-white p-5 shadow-sm sm:p-6">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="break-all text-lg font-bold text-brand-primary">{booking.pnr}</h3>
        <span className={`rounded-full px-3 py-1 text-xs font-semibold ${statusStyles[booking.status]}`}>
          {statusLabels[booking.status]}
        </span>
      </div>

      {"trip" in booking ? <>
        <div className="mt-4 rounded-xl bg-slate-50 p-4">
          <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-lg font-bold text-gray-900">
            {booking.trip.from} <FiArrowRight aria-label="đến" role="img" /> {booking.trip.to}
          </p>
          <p className="mt-1 text-sm text-gray-700">Khởi hành {detailTime(booking.trip.time)}</p>
        </div>
        <dl className="my-5 grid grid-cols-1 gap-x-5 gap-y-3 text-sm sm:grid-cols-2">
          {[
            ["Mã chuyến", booking.trip.code || `#${booking.trip.id}`],
            ["Thời gian đặt vé", detailTime(booking.createdAt)],
            ...(booking.user ? [["Họ tên khách hàng", booking.user.fullName || "—"],
              ["Số điện thoại đặt vé", booking.user.phone || "—"]] : []),
          ].map(([label, value]) => <div key={label}>
            <dt className="text-gray-600">{label}</dt>
            <dd className="mt-0.5 break-words font-semibold text-gray-900">{value}</dd>
          </div>)}
        </dl>
        <h4 className="text-sm font-bold text-gray-900">Ghế đã đặt</h4>
        {booking.tickets.length ? <ul className="mt-2 divide-y divide-gray-200 rounded-xl border border-gray-200 text-sm">
          {booking.tickets.map((ticket) => <li key={ticket.seatCode} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5">
            <span className="font-bold text-gray-900">Ghế {ticket.seatCode}</span>
            <span className="text-gray-700">
              {statusLabels[ticket.status]}{ticket.paymentMethod && paymentLabels[ticket.paymentMethod] ? ` · ${paymentLabels[ticket.paymentMethod]}` : ""}
            </span>
            <span className="font-semibold tabular-nums text-gray-900">{formatPrice(ticket.unitPrice)}</span>
          </li>)}
        </ul> : <p className="mt-2 text-sm text-gray-700">{booking.seatNumber || "—"}</p>}
        <dl className="mt-5 space-y-2 border-t border-gray-200 pt-4">
          <div className="flex flex-wrap items-center justify-between gap-x-2">
            <dt className="font-semibold text-gray-900">Tổng tiền</dt>
            <dd className="text-xl font-bold tabular-nums text-brand-primary">{formatPrice(booking.totalPrice)}</dd>
          </div>
          {booking.refundDue > 0 && <div className="flex flex-wrap justify-between gap-x-2 text-sm text-gray-700">
            <dt>Số tiền chờ hoàn</dt><dd>{formatPrice(booking.refundDue)}</dd>
          </div>}
        </dl>
      </> : <p className="mt-4 border-t border-gray-200 pt-4 text-sm text-gray-700">
        Chi tiết chuyến và ghế hiện chưa khả dụng.
      </p>}
      {booking.status === "PENDING" && <Link href={"/payment?pnr=" + encodeURIComponent(booking.pnr)} className="mt-4 inline-block font-semibold text-brand-primary underline">
        Thanh toán đơn này
      </Link>}
    </article>
  );
}

export default function Lookup() {
  const [pnr, setPnr] = useState("");
  const [results, setResults] = useState<OrderLookupResult[] | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState("");

  const handleSearch = async (event?: FormEvent<HTMLFormElement>) => {
    event?.preventDefault();
    const reference = pnr.trim();
    if (!reference || isLoading) return;

    setIsLoading(true);
    setError("");
    setResults(null);
    try {
      const params = new URLSearchParams({ pnr: reference });
      const response = await requestJson<{ data: OrderLookupResult[] }>(`/api/bookings?${params}`);
      if (!Array.isArray(response.data)) throw new Error("Dữ liệu tra cứu không hợp lệ.");
      setResults(response.data);
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) setResults([]);
      else setError(getErrorMessage(error));
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="mx-auto max-w-3xl px-4 py-12">
      <h1 className="mb-8 text-center text-3xl font-bold text-gray-900">Tra cứu thông tin vé</h1>

      <div className="mb-8 rounded-2xl border border-gray-200 bg-white p-5 shadow-sm sm:p-6">
        <Link href="/payment" className="mb-4 inline-block font-semibold text-brand-primary underline">Thanh toán đơn đang chờ</Link>
        <form method="post" onSubmit={handleSearch} aria-busy={isLoading}>
          <fieldset disabled={isLoading} className="space-y-4">
            <div>
              <label htmlFor="lookup-pnr" className="block text-sm font-semibold text-gray-800">Mã đặt chỗ</label>
              <input id="lookup-pnr" name="pnr" required maxLength={30} autoComplete="off" value={pnr}
                onChange={(event) => setPnr(event.target.value)} placeholder="SGU-..." className={inputClass} />
            </div>
            <button type="submit" disabled={!pnr.trim()}
              className="w-full rounded-xl bg-brand-primary px-6 py-3.5 font-bold text-white shadow-sm hover:bg-brand-dark disabled:cursor-not-allowed disabled:opacity-60">
              {isLoading ? "Đang tra cứu…" : "Tra cứu"}
            </button>
          </fieldset>
        </form>
      </div>

      {error && <div role="alert" className="mb-6 rounded-xl bg-red-50 p-4 text-red-700">
        <p>{error}</p>
        <button type="button" onClick={() => handleSearch()} className="mt-2 underline">Thử lại</button>
      </div>}
      <section aria-live="polite">
        {results !== null && <>
          <h2 className="mb-4 text-lg font-bold text-gray-800">Kết quả tra cứu</h2>
          {results.length ? <div className="space-y-4">
            {results.map((booking) => <BookingCard key={booking.pnr} booking={booking} />)}
          </div> : (
            <div className="rounded-2xl border border-gray-200 bg-white p-6 text-center shadow-sm">
              <p className="text-gray-700">Không tìm thấy vé. Vui lòng kiểm tra lại mã đặt chỗ.</p>
              <Link href="/trips" className="mt-4 inline-flex items-center gap-2 font-semibold text-brand-primary hover:underline">
                Tìm chuyến xe <FiArrowRight aria-hidden="true" />
              </Link>
            </div>
          )}
        </>}
      </section>
    </div>
  );
}
