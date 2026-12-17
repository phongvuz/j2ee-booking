"use client";

import { useCallback, useEffect, useId, useRef, useState, type ReactNode } from "react";
import { buttonClass, cardClass, inputClass } from "@/components/admin/ManagePage";
import OperationForm from "@/components/admin/OperationForm";
import SeatMap from "@/components/trips/SeatMap";
import generateSeats, { bookingSeatCode } from "@/components/trips/seatUtils";
import { useRemoteData } from "@/hooks/useRemoteData";
import { ApiError, requestJson } from "@/lib/api-client";
import type { PublicTrip, SeatState } from "@/lib/booking-api";
import { normalizeSeat } from "@/lib/seats";
import type { SpringPage } from "@/lib/spring";
import { formatTripTime, resolveLocationName } from "@/lib/trip-display";

export default function CounterOrderForm({ children }: { children: ReactNode }) {
  const [started, setStarted] = useState(false);
  return <details className={cardClass} onToggle={(event) => { if (event.currentTarget.open) setStarted(true); }}>
    <summary className="cursor-pointer font-bold">Tạo đơn tại quầy</summary>
    {started && <CounterOrderFields>{children}</CounterOrderFields>}
  </details>;
}

function CounterOrderFields({ children }: { children: ReactNode }) {
  const [page, setPage] = useState(1);
  const [tripId, setTripId] = useState("");
  const [selected, setSelected] = useState<string[]>([]);
  const [showSeats, setShowSeats] = useState(false);
  const loadTrips = useCallback(async (signal: AbortSignal) => {
    const { data } = await requestJson<{ data: SpringPage<PublicTrip> }>(`/api/trips/bookable?page=${page}`, { signal });
    if (!Array.isArray(data?.content)) throw new ApiError("Danh sách chuyến xe trả về không hợp lệ.", 502);
    return data;
  }, [page]);
  const { data, error, loading, refresh } = useRemoteData(loadTrips, null);
  const trip = data?.content.find((item) => String(item.tripId) === tripId);

  function changeTrip(id: string) {
    setTripId(id);
    setSelected([]);
  }

  function changePage(nextPage: number) {
    changeTrip("");
    setPage(nextPage);
  }

  return <OperationForm operation="counter-create" label="Tạo đơn" submitDisabled={!trip || !selected.length || loading || Boolean(error)}
    confirm="Xác nhận thông tin đơn và số tiền đã thu nếu chọn phương thức thanh toán?"
    onReset={() => { changeTrip(""); refresh(); }}>
    <div className="flex flex-wrap items-start gap-3">
      <div className="min-w-0 w-full sm:w-auto">
        <label className="grid text-sm">Chuyến xe
          <select name="tripId" value={tripId} disabled={loading || Boolean(error)} onChange={(event) => changeTrip(event.target.value)}
            className={`${inputClass} w-full`}>
            <option value="">{loading ? "Đang tải chuyến xe…" : "Chọn chuyến xe"}</option>
            {data?.content.map((item) => {
              const { departureTime, dateFormatted } = formatTripTime(item.departsAt);
              return <option key={item.tripId} value={item.tripId}>
                #{item.tripId} · {resolveLocationName(item.departure)} – {resolveLocationName(item.destination)} · {departureTime} {dateFormatted}
              </option>;
            })}
          </select>
        </label>
        {error && <p role="alert" className="mt-1 text-sm text-red-800">{error}{" "}
          <button className="font-semibold underline" type="button" onClick={refresh}>Thử lại</button>
        </p>}
        {!loading && !error && !data?.content.length && <p className="mt-1 text-sm text-slate-600" role="status">
          {page === 1 ? "Hiện chưa có chuyến đang mở bán còn ghế." : "Không có chuyến còn ghế ở trang này."}
        </p>}
        {(page > 1 || (data?.totalPages ?? 0) > 1) && <div className="mt-2 flex items-center gap-3 text-sm">
          <button type="button" onClick={() => changePage(page - 1)} disabled={loading || page === 1} className="underline disabled:text-slate-400">Trang trước</button>
          <span>Trang {page}</span>
          <button type="button" onClick={() => changePage(page + 1)} disabled={loading || Boolean(error) || page >= (data?.totalPages ?? 0)} className="underline disabled:text-slate-400">Trang sau</button>
        </div>}
      </div>
      <div className="grid text-sm">
        <span>Mã ghế</span>
        <input type="hidden" name="seats" value={selected.join(",")} />
        <button type="button" disabled={!trip || loading || Boolean(error)} aria-haspopup="dialog" className={buttonClass}
          onClick={() => setShowSeats(true)}>{selected.length ? `Đổi ghế (${selected.join(", ")})` : "Chọn ghế trên sơ đồ"}</button>
        {showSeats && trip && <CounterSeatDialog trip={trip} value={selected} onClose={() => setShowSeats(false)}
          onConfirm={(seats) => { setSelected(seats); setShowSeats(false); }} />}
      </div>
      <label className="grid text-sm">Tên hành khách<input name="customerName" required maxLength={150} className={inputClass} /></label>
      <label className="grid text-sm">Số điện thoại<input name="customerPhone" type="tel" required maxLength={12} className={inputClass} /></label>
      <label className="grid text-sm">Email nhận vé<input name="email" type="email" maxLength={254} className={inputClass} /></label>
    </div>
    {children}
  </OperationForm>;
}

function CounterSeatDialog({ trip, value, onClose, onConfirm }: {
  trip: PublicTrip; value: string[]; onClose: () => void; onConfirm: (seats: string[]) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const titleId = useId();
  const [draft, setDraft] = useState(value);
  const [limitMessage, setLimitMessage] = useState("");

  useEffect(() => { if (!dialog.current?.open) dialog.current?.showModal(); }, []);

  const loadSeats = useCallback(async (signal: AbortSignal) => {
    const { data } = await requestJson<{ data: SeatState[] }>(`/api/trips/${trip.tripId}/selection`, { signal });
    if (!Array.isArray(data) || data.some((item) => typeof item?.seat !== "string" || typeof item.booked !== "boolean")) {
      throw new ApiError("Tình trạng ghế trả về không hợp lệ.", 502);
    }
    return data;
  }, [trip.tripId]);

  const { data, loading, error, refresh } = useRemoteData<SeatState[]>(loadSeats, []);
  const seats = generateSeats(data.filter((item) => item.booked).map((item) => item.seat), trip.bus.seatCount);
  const held = data.filter((item) => !item.booked).map((item) => normalizeSeat(item.seat));
  const picked = seats.filter((seat) => !seat.isBooked && !held.includes(seat.id) && draft.includes(bookingSeatCode(seat)));
  const pickedCodes = picked.map(bookingSeatCode);
  const staleCodes = draft.filter((code) => !pickedCodes.includes(code));

  return <dialog ref={dialog} aria-labelledby={titleId} onClose={onClose}
    className="m-auto max-h-[90dvh] w-[calc(100%-2rem)] max-w-3xl overflow-y-auto rounded-2xl bg-white p-4 text-slate-900 shadow-xl backdrop:bg-black/50 sm:p-6">
    <h2 id={titleId} className="mb-3 text-lg font-bold">Sơ đồ ghế chuyến #{trip.tripId}</h2>
    {loading ? <p role="status">Đang tải tình trạng ghế…</p> : error ? <p role="alert" className="text-red-800">{error}{" "}
      <button type="button" className="font-semibold underline" onClick={refresh}>Thử lại</button>
    </p> : <>
      <SeatMap seats={seats} selectedSeats={picked.map((seat) => seat.id)} remoteSeatNumbers={held} isRealtimeEnabled isSubmitting={false}
        onToggleSeat={(id) => {
          const seat = seats.find((item) => item.id === id);
          if (!seat || seat.isBooked || held.includes(id)) return;
          const code = bookingSeatCode(seat);
          if (!pickedCodes.includes(code) && pickedCodes.length >= 5) {
            setLimitMessage("Mỗi đơn chỉ được chọn tối đa 5 ghế.");
            return;
          }
          setLimitMessage("");
          setDraft(pickedCodes.includes(code) ? pickedCodes.filter((item) => item !== code) : [...pickedCodes, code]);
        }} />
      {!!staleCodes.length && <p role="alert" className="mt-2 text-red-800">Ghế {staleCodes.join(", ")} không còn trống.</p>}
      {limitMessage && <p role="alert" className="mt-2 text-red-800">{limitMessage}</p>}
      <p role="status" className="mt-2 text-slate-700">Đã chọn {pickedCodes.length}/5 ghế{pickedCodes.length ? ` · ${pickedCodes.join(", ")}` : ""}</p>
    </>}
    <div className="mt-4 flex justify-end gap-3">
      <button type="button" className={inputClass} onClick={() => dialog.current?.close()}>Đóng</button>
      <button type="button" className={buttonClass} disabled={loading || Boolean(error) || (!pickedCodes.length && !value.length)}
        onClick={() => { dialog.current?.close(); onConfirm(pickedCodes); }}>
        {value.length > 0 && !pickedCodes.length ? "Xóa lựa chọn" : "Xác nhận ghế"}
      </button>
    </div>
  </dialog>;
}
