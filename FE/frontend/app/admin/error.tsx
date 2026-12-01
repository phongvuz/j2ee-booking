"use client";

export default function AdminError({ reset }: { reset: () => void }) {
  return <div role="alert" className="space-y-3 rounded-xl bg-red-50 p-5 text-red-800">
    <p>Không tải được dữ liệu vận hành. Kiểm tra kết nối dịch vụ rồi thử lại.</p>
    <button onClick={reset} className="font-semibold underline">Thử lại</button>
  </div>;
}
