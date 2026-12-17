import { randomUUID } from "node:crypto";
import { ApiError, errorDetails, getErrorMessage } from "@/lib/api-client";

const services = {
  auth: () => process.env.AUTH_SERVICE_URL ?? "http://127.0.0.1:8090",
  trip: () => process.env.TRIP_SERVICE_URL ?? "http://127.0.0.1:8080",
  booking: () => process.env.BOOKING_SERVICE_URL ?? "http://127.0.0.1:8081",
  employee: () => process.env.EMPLOYEE_SERVICE_URL ?? "http://127.0.0.1:8082",
};

export type Service = keyof typeof services;
export type SpringPage<T> = { content: T[]; page: number; size: number; totalElements: number; totalPages: number };

const serviceNames: Record<Service, string> = { auth: "đăng nhập", trip: "chuyến xe", booking: "đặt vé", employee: "nhân sự" };

class SpringResponseError extends ApiError {
  constructor(message: string | undefined, status: number, readonly summary: string, errors?: unknown[]) {
    super(message || summary, status, errors);
  }
}

export function springPageError(error: unknown): string {
  if (!(error instanceof ApiError)) throw error;
  return error instanceof SpringResponseError && (error.status ?? 0) >= 500 ? error.summary : getErrorMessage(error);
}

export async function spring<T>(service: Service, path: string, options: RequestInit = {}, token?: string): Promise<T> {
  const headers = new Headers(options.headers);
  if (options.body) headers.set("Content-Type", "application/json");
  if (token) headers.set("Authorization", `Bearer ${token}`);
  const name = serviceNames[service];
  const url = URL.parse(path, services[service]());
  if (!url || (url.protocol !== "http:" && url.protocol !== "https:")) {
    throw new ApiError(`Địa chỉ kết nối dịch vụ ${name} không hợp lệ.`, 500);
  }
  const signal = AbortSignal.timeout(7000);
  let response: Response;
  let result;
  try {
    response = await fetch(url, { ...options, headers, cache: "no-store", redirect: "error", signal });
    if (response.status === 204) return undefined as T;
    result = await response.json().catch((error) => {
      if (!(error instanceof SyntaxError)) throw error;
      return null;
    });
  } catch (error) {
    if (signal.aborted) throw new ApiError(`Dịch vụ ${name} không phản hồi trong 7 giây.`, 504);
    const cause = error instanceof Error ? error.cause as NodeJS.ErrnoException | undefined : undefined;
    const reason = cause?.code === "ECONNREFUSED" ? " (kết nối bị từ chối)" : "";
    throw new ApiError(`Không kết nối được dịch vụ ${name}${reason}.`, 503);
  }
  if (!response.ok) {
    const message = [result?.detail, result?.message].find((value): value is string => typeof value === "string" && Boolean(value.trim()));
    if (response.status === 401 && (!message || message === "Authentication required")) {
      throw new ApiError("Phiên đăng nhập không hợp lệ. Vui lòng đăng nhập lại.", 401);
    }
    if (response.status === 403 && (!message || message === "Admin access required" || message === "Access denied")) {
      throw new ApiError("Tài khoản không có quyền thực hiện thao tác này.", 403);
    }
    throw new SpringResponseError(message, response.status, `Dịch vụ ${name} trả lỗi HTTP ${response.status}.`,
      errorDetails(result?.errors ?? result?.details));
  }
  if (result === null) throw new ApiError(`Dịch vụ ${name} trả phản hồi JSON không hợp lệ.`, 502);
  return result as T;
}

export function springError(error: unknown) {
  if (error instanceof ApiError) {
    const hideDetails = error instanceof SpringResponseError && (error.status ?? 0) >= 500;
    return Response.json({ success: false, message: hideDetails ? error.summary : error.message,
      errors: hideDetails ? undefined : error.errors }, { status: error.status ?? 400 });
  }
  const reference = randomUUID();
  console.error("Spring adapter failed", reference, error);
  return Response.json({ success: false, message: `Máy chủ gặp lỗi khi xử lý yêu cầu. Mã lỗi ${reference}.` }, { status: 500 });
}
