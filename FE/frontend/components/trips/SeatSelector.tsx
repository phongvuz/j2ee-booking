"use client";

import { useEffect, useRef, useState } from "react";
import SeatMap from "./SeatMap";
import BookingForm from "./BookingForm";
import generateSeats, { bookingSeatCode } from "./seatUtils";
import { openVnpayCheckout } from "@/components/payments/VnpayCheckoutForm";
import { ApiError, getErrorMessage, requestJson } from "@/lib/api-client";
import type { SeatState } from "@/lib/booking-api";
import { normalizeSeat } from "@/lib/seats";
import { formatPrice } from "@/lib/trip-display";

type Created = { pnr: string; totalPrice: number; expiresAt: string };

export default function SeatSelector({ tripId, pricePerSeat, capacity, bookedSeats = [] }: {
  tripId: number; pricePerSeat: number; capacity: number; bookedSeats?: string[];
}) {
  const path = `/api/trips/${tripId}/selection`;
  const [availability, setAvailability] = useState<SeatState[]>([]);
  const [name, setName] = useState("");
  const [phone, setPhone] = useState("");
  const [email, setEmail] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [availabilityError, setAvailabilityError] = useState("");
  const [canBookAsGuest, setCanBookAsGuest] = useState(false);
  const [connected, setConnected] = useState(false);
  const [created, setCreated] = useState<Created | null>(null);
  const active = useRef(false);
  const revision = useRef(0);

  async function sync(signal?: AbortSignal) {
    const version = ++revision.current;
    try {
      const snapshot = await requestJson<{ data: SeatState[] }>(path, { signal });
      if (version !== revision.current || signal?.aborted) return;
      if (!Array.isArray(snapshot.data)) throw new ApiError("Máy chủ trả sơ đồ ghế không hợp lệ.", 502);
      setAvailability(snapshot.data);
      setAvailabilityError("");
      setConnected(true);
    } catch (error) {
      if (version === revision.current && !signal?.aborted) {
        setAvailabilityError(getErrorMessage(error));
        setConnected(false);
      }
    }
  }

  useEffect(() => {
    if (created) return;
    const abort = new AbortController();
    const refresh = () => { if (!active.current) void sync(abort.signal); };
    refresh();
    // ponytail: poll the shared database snapshot. Switch to events if polling load matters.
    const timer = setInterval(refresh, 4000);
    return () => { abort.abort(); clearInterval(timer); };
    // path changes only when the component changes trip.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [path, created]);

  const selected = availability.filter(({ mine }) => mine);
  const selectedSeats = selected.map(({ seat }) => normalizeSeat(seat));
  const heldByOthers = availability.filter(({ booked, mine }) => !booked && !mine).map(({ seat }) => normalizeSeat(seat));
  const seats = generateSeats(connected ? availability.filter(({ booked }) => booked).map(({ seat }) => seat) : bookedSeats, capacity);

  async function toggle(seat: string) {
    if (active.current) return;
    const mine = selected.find((item) => normalizeSeat(item.seat) === seat);
    const picked = seats.find((item) => item.id === seat);
    if (!picked) return;
    active.current = true;
    ++revision.current;
    setBusy(true);
    setError("");
    try {
      await requestJson(path, { method: "POST", body: JSON.stringify({
        seat: bookingSeatCode(picked), selected: !mine,
      }) });
    } catch (error) { setError(getErrorMessage(error)); }
    finally { await sync(); active.current = false; setBusy(false); }
  }

  async function checkout(asGuest = false) {
    if (active.current || (!created && (!connected || !selected.length))) return;
    active.current = true;
    setBusy(true);
    setError("");
    let order = created;
    try {
      if (!order) {
        const result = await requestJson<{ data: Created }>("/api/bookings", { method: "POST",
          body: JSON.stringify({ tripId, seats: selected.map(({ seat }) => seat), fullName: name, phone, email, asGuest }),
        });
        order = result.data;
        setCreated(order);
      }
      await openVnpayCheckout(order.pnr, phone.trim());
    } catch (error) {
      setError(getErrorMessage(error));
      if (error instanceof ApiError && error.errors?.includes("BOOKING_SESSION_EXPIRED")) setCanBookAsGuest(true);
      if (!order) await sync();
    }
    finally { active.current = false; setBusy(false); }
  }

  if (created) return <section className="mx-auto max-w-lg rounded-xl bg-white p-6 shadow-sm">
    <h3 className="text-xl font-bold">Đơn đang chờ thanh toán</h3>
    <p className="mt-2">Mã đặt chỗ <strong>{created.pnr}</strong> · {formatPrice(created.totalPrice)}</p>
    <p className="text-sm text-slate-600">Thanh toán trước {new Date(created.expiresAt).toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })}.</p>
    {error && <p role="alert" className="mt-4 text-sm text-red-700">{error}</p>}
    <button type="button" disabled={busy} onClick={() => void checkout()}
      className="mt-4 w-full rounded-lg bg-brand-primary px-4 py-3 font-semibold text-white hover:bg-brand-dark disabled:opacity-60">
      {busy ? "Đang mở VNPay…" : "Tiếp tục thanh toán qua VNPay"}
    </button>
  </section>;

  return <div className="flex flex-col gap-8 md:flex-row">
    <div className="md:w-7/12">
      {availabilityError && <p role="alert" className="mb-3 rounded-lg bg-red-50 p-3 text-sm text-red-800">Không cập nhật được tình trạng ghế. {availabilityError}</p>}
      <SeatMap seats={seats} selectedSeats={selectedSeats} remoteSeatNumbers={heldByOthers}
        isRealtimeEnabled isSubmitting={busy || !connected} onToggleSeat={(seat) => void toggle(seat)} />
    </div>
    <div className="md:w-5/12">
      <BookingForm tripId={tripId} selectedSeats={selectedSeats} pricePerSeat={pricePerSeat}
        totalPrice={selectedSeats.length * pricePerSeat} passengerName={name} passengerPhone={phone} passengerEmail={email}
        isSubmitting={busy || !connected} errorMessage={error} canBookAsGuest={canBookAsGuest}
        onNameChange={setName} onPhoneChange={setPhone} onEmailChange={setEmail} onSubmit={(event) => {
          event.preventDefault();
          void checkout((event.nativeEvent as SubmitEvent).submitter?.getAttribute("value") === "guest");
        }} />
    </div>
  </div>;
}
