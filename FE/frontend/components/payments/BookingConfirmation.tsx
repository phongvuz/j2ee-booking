import Link from "next/link";
import { FiCheckCircle } from "react-icons/fi";
import type { PaymentState, VietqrPaymentInfo } from "@/types/payment";
import PaymentPanel from "@/components/payments/PaymentPanel";

interface BookingConfirmationProps {
  pnr: string;
  passengerName: string;
  trip: { id: number; from: string; to: string; time: Date };
  seats: string[];
  total: number;
  state: PaymentState;
  paymentInfo: VietqrPaymentInfo | null;
  canPay: boolean;
  configurationError?: string;
}

export default function BookingConfirmation({ pnr, passengerName, trip, seats, total, state, paymentInfo,
  canPay, configurationError = "" }: BookingConfirmationProps) {
  const departure = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short", timeZone: "Asia/Ho_Chi_Minh" }).format(trip.time);
  return <div className="min-h-screen bg-gray-100 px-4 py-12">
    <div className="mx-auto max-w-2xl rounded-xl border border-gray-200 bg-white p-6 shadow-sm sm:p-8">
      <FiCheckCircle aria-hidden="true" className="mx-auto mb-4 text-5xl text-green-600" />
      <h1 className="mb-3 text-center text-3xl font-bold text-gray-800">Thông tin đặt vé</h1>
      <p className="mb-6 text-center text-gray-600">Lượt đặt chỗ của bạn đã được lưu vào hệ thống.</p>
      <dl className="mb-6 space-y-3 rounded-lg border border-gray-200 bg-gray-50 p-5 text-sm">
        <div><dt className="text-gray-500">Mã đặt chỗ</dt><dd className="break-all font-bold text-blue-700">{pnr}</dd></div>
        <div><dt className="text-gray-500">Hành khách</dt><dd className="font-semibold">{passengerName}</dd></div>
        <div><dt className="text-gray-500">Chuyến xe</dt><dd className="font-semibold">#{trip.id} · {trip.from} → {trip.to}</dd></div>
        <div><dt className="text-gray-500">Khởi hành</dt><dd className="font-semibold">{departure}</dd></div>
        <div><dt className="text-gray-500">Ghế đã đặt</dt><dd className="font-semibold">{seats.join(", ")}</dd></div>
        <div><dt className="text-gray-500">Tổng tiền</dt><dd className="text-lg font-bold text-brand-primary">{total.toLocaleString("vi-VN")} đ</dd></div>
      </dl>
      <PaymentPanel key={`${state.status}:${state.bookingStatus}`} state={state} paymentInfo={paymentInfo} canPay={canPay} configurationError={configurationError} />
      <p className="mb-6 text-sm text-gray-500">Vui lòng giữ riêng mã đặt chỗ và xuất trình khi ra bến xe.</p>
      <Link href="/" className="block rounded-md bg-brand-primary px-6 py-3 text-center font-bold text-white hover:bg-brand-dark">Trở về trang chủ</Link>
    </div>
  </div>;
}
