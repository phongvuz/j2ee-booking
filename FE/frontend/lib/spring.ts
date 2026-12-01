import { ApiError } from "@/lib/api-client";

const services = {
  auth: () => process.env.AUTH_SERVICE_URL ?? "http://127.0.0.1:8090",
  trip: () => process.env.TRIP_SERVICE_URL ?? "http://127.0.0.1:8080",
  booking: () => process.env.BOOKING_SERVICE_URL ?? "http://127.0.0.1:8081",
  employee: () => process.env.EMPLOYEE_SERVICE_URL ?? "http://127.0.0.1:8082",
};

export type Service = keyof typeof services;
export type SpringPage<T> = { content: T[]; page: number; size: number; totalElements: number; totalPages: number };

export async function spring<T>(service: Service, path: string, options: RequestInit = {}, token?: string): Promise<T> {
  const headers = new Headers(options.headers);
  if (options.body) headers.set("Content-Type", "application/json");
  if (token) headers.set("Authorization", `Bearer ${token}`);
  let response: Response;
  try {
    response = await fetch(new URL(path, services[service]()), {
      ...options, headers, cache: "no-store", redirect: "error", signal: AbortSignal.timeout(7000),
    });
  } catch {
    throw new ApiError("Không kết nối được dịch vụ. Vui lòng thử lại.", 503);
  }
  if (response.status === 204) return undefined as T;
  const result = await response.json().catch(() => null);
  if (!response.ok) {
    throw new ApiError(result?.detail || result?.message || "Dịch vụ từ chối yêu cầu.", response.status);
  }
  if (result === null) throw new ApiError("Dịch vụ trả dữ liệu không hợp lệ.", 502);
  return result as T;
}

export function springError(error: unknown) {
  if (error instanceof ApiError) {
    return Response.json({ success: false, message: error.message }, { status: error.status ?? 400 });
  }
  console.error("Spring adapter failed", error);
  return Response.json({ success: false, message: "Không thể xử lý yêu cầu." }, { status: 500 });
}
