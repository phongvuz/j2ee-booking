"use client";

import ErrorScreen from "@/components/ErrorScreen";

export default function Error({ error, retry }: { error: Error & { digest?: string }; retry: () => void }) {
  return <ErrorScreen title="Không thể hiển thị lịch sử đặt vé"
    message="Trang lịch sử đặt vé gặp lỗi khi xử lý hoặc hiển thị dữ liệu." reference={error.digest} onRetry={retry} />;
}
