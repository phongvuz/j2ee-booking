export type AuthMode = "login" | "register";

const authErrors: Record<string, string> = {
  session_required: "Bạn cần đăng nhập để mở trang này.",
  session_expired: "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.",
  session_unavailable: "Không thể gia hạn phiên vì dịch vụ đăng nhập không phản hồi hoặc đang báo lỗi. Hãy thử lại sau.",
  unavailable: "Hệ thống chưa bật đăng nhập bằng Google.",
  google_unavailable: "Không lấy được cấu hình đăng nhập từ dịch vụ tài khoản. Hãy thử lại sau.",
  google_exchange_failed: "Dịch vụ tài khoản gặp lỗi khi đổi mã xác thực Google. Hãy thử lại sau.",
  google_code_invalid: "Mã xác thực Google không hợp lệ, đã hết hạn hoặc đã được dùng.",
  google: "Google không xác thực được tài khoản. Hãy thử đăng nhập lại.",
  google_login_failed: "Google không xác thực được tài khoản. Hãy thử đăng nhập lại.",
  access_denied: "Yêu cầu đăng nhập Google bị từ chối hoặc đã bị hủy.",
  invalid_login_context: "Phiên đăng nhập Google không còn hợp lệ. Hãy bắt đầu lại từ nút Đăng nhập bằng Google.",
  account_unavailable: "Tài khoản chưa thể đăng nhập bằng Google. Hãy đăng nhập bằng mật khẩu hoặc liên hệ nhà xe.",
  account_conflict: "Tài khoản Google xung đột với tài khoản đã có.",
  account_link_required: "Email đã có tài khoản. Hãy đăng nhập bằng mật khẩu rồi liên kết Google trong Hồ sơ.",
  google_already_linked: "Tài khoản Google này đã được liên kết.",
  google_email_not_verified: "Google chưa xác minh địa chỉ email của tài khoản này.",
};

export function authErrorMessage(value: unknown) {
  return typeof value === "string" && Object.hasOwn(authErrors, value) ? authErrors[value] : undefined;
}

export function authModalUrl(pathname: string, search: string, mode: AuthMode | null) {
  const params = new URLSearchParams(search);
  if (mode) params.set("auth", mode);
  else {
    params.delete("auth");
    params.delete("next");
    params.delete("authError");
  }
  const query = params.toString();
  return `${pathname}${query ? `?${query}` : ""}`;
}

export function safeAuthReturnTo(value: string | null | undefined) {
  if (!value?.startsWith("/") || value.startsWith("//") || /[\\\u0000-\u0020]/.test(value)) return null;
  const url = new URL(value, "https://nomad.local");
  if (url.origin !== "https://nomad.local" || ["/login", "/register", "/admin/login", "/auth/renew", "/auth/callback"].includes(url.pathname)) return null;
  return `${authModalUrl(url.pathname, url.search, null)}${url.hash}`;
}
