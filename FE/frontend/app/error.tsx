"use client";

import { useEffect } from "react";
import ErrorScreen from "@/components/ErrorScreen";

export default function Error({
  error,
  retry,
}: {
  error: Error & { digest?: string };
  retry: () => void;
}) {
  useEffect(() => {
    console.error("Application Error:", error);
  }, [error]);

  return <ErrorScreen title="Không thể hiển thị trang"
    message="Trang gặp lỗi khi xử lý dữ liệu. Hãy thử tải lại."
    reference={error.digest} onRetry={retry} />;
}
