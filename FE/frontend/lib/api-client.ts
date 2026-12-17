export class ApiError extends Error {
  constructor(message: string, public status?: number, public errors?: unknown[]) {
    super(message);
    this.name = "ApiError";
  }
}

export function getErrorMessage(error: unknown, fallback = "Có lỗi xảy ra. Vui lòng thử lại!") {
  const message = error instanceof Error ? error.message.trim() || fallback : fallback;
  const details = error instanceof ApiError ? error.errors?.flatMap((item) => {
    const detail = typeof item === "string" ? item : item && typeof item === "object" && "message" in item ? item.message : null;
    return typeof detail === "string" && detail.trim() && !/^[A-Z][A-Z0-9_]+$/.test(detail) && !message.includes(detail) ? [detail] : [];
  }) : undefined;
  return [message, ...new Set(details)].join("\n");
}

export function errorDetails(value: unknown): unknown[] | undefined {
  if (Array.isArray(value)) return value;
  if (value && typeof value === "object") {
    return Object.entries(value).map(([field, message]) => ({ path: [field], message }));
  }
}

// Chỉ thêm tham số có giá trị; không cần timestamp để tránh cache.
export function buildQuery(params: object): string {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") {
      query.set(key, String(value));
    }
  }
  return query.toString();
}

export async function requestJson<T>(url: string, options: RequestInit = {}): Promise<T> {
  const headers = new Headers(options.headers);
  if (options.body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  let response: Response;
  try {
    response = await fetch(url, { cache: "no-store", ...options, headers });
  } catch (error) {
    if (options.signal?.aborted || error instanceof Error && error.name === "AbortError") throw error;
    if (error instanceof Error && error.name === "TimeoutError") throw new ApiError("Máy chủ không phản hồi trong thời gian chờ.", 504);
    if (error instanceof TypeError) throw new ApiError("Không kết nối được máy chủ. Kiểm tra kết nối rồi thử lại.", 503);
    throw error;
  }
  let data: T & { success?: boolean; message?: string; errors?: unknown[] };
  try {
    data = await response.json();
  } catch (error) {
    if (options.signal?.aborted || error instanceof Error && error.name === "AbortError") throw error;
    if (error instanceof Error && error.name === "TimeoutError") throw new ApiError("Máy chủ không phản hồi trong thời gian chờ.", 504);
    throw new ApiError(response.ok ? "Máy chủ trả phản hồi JSON không hợp lệ." : `Máy chủ trả lỗi HTTP ${response.status}.`, response.ok ? 502 : response.status);
  }
  if (!data || !response.ok || data.success === false) {
    throw new ApiError(data?.message || (response.ok ? "Máy chủ trả kết quả không hợp lệ." : `Máy chủ trả lỗi HTTP ${response.status}.`), response.status, errorDetails(data?.errors));
  }
  return data;
}
