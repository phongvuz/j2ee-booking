import { ApiError } from "@/lib/api-client";

// Chỉ dùng từ Route Handler hoặc Server Component.
export async function requestBookingPayment(path: string, options?: RequestInit) {
  const bookingUrl = process.env.BOOKING_SERVICE_URL || "http://127.0.0.1:8081";
  const url = URL.parse("/api/v1/payments/vnpay" + path, bookingUrl);
  if (!url || !["http:", "https:"].includes(url.protocol)) throw new ApiError("Địa chỉ dịch vụ thanh toán không hợp lệ.", 500);
  const signal = AbortSignal.timeout(5000);
  try {
    const response = await fetch(url, { ...options, cache: "no-store", redirect: "error", signal });
    return response.body ? new Response(await response.arrayBuffer(), response) : response;
  } catch {
    throw signal.aborted ? new ApiError("Dịch vụ thanh toán không phản hồi trong 5 giây.", 504)
      : new ApiError("Không kết nối được dịch vụ thanh toán.", 503);
  }
}
