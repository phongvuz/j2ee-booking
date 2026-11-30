// Chỉ dùng từ Route Handler hoặc Server Component.
export function requestBookingPayment(path: string, options?: RequestInit) {
  const bookingUrl = process.env.BOOKING_SERVICE_URL || "http://127.0.0.1:8081";
  return fetch(new URL("/api/v1/payments/vnpay" + path, bookingUrl), {
    ...options,
    cache: "no-store",
    redirect: "error",
    signal: AbortSignal.timeout(5000),
  });
}
