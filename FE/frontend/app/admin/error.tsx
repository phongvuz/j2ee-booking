"use client";

import ErrorScreen from "@/components/ErrorScreen";

export default function AdminError({ error, retry }: { error: Error & { digest?: string }; retry: () => void }) {
  return <ErrorScreen title="Không thể hiển thị trang quản trị"
    message="Trang quản trị gặp lỗi khi xử lý hoặc hiển thị dữ liệu." reference={error.digest} onRetry={retry} />;
}
