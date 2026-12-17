"use client";

import ErrorScreen from "@/components/ErrorScreen";
import "./globals.css";

export default function GlobalError({ error, retry }: { error: Error & { digest?: string }; retry: () => void }) {
  return <html lang="vi">
    <body>
      <ErrorScreen title="Không thể tải website" message="Giao diện chung gặp lỗi khi khởi tạo."
        reference={error.digest} onRetry={retry} />
    </body>
  </html>;
}
