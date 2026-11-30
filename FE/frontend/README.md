# Giao diện đặt vé

Ứng dụng Next.js giữ giao diện khách hàng và quản trị. Các màn hình cần dữ liệu đang chờ REST API Spring Boot.

Chạy tại thư mục này.

~~~sh
npm ci
npm run dev
~~~

Mở http://localhost:3000. Trang chủ và danh sách chuyến hiển thị trạng thái chờ dữ liệu.
Đăng nhập, đặt vé và tra cứu đang chờ nối API. Trang quản trị chuyển về trang đăng nhập.

Trang `/payment` thanh toán đơn đã có PNR bằng VNPay Sandbox. Trang `/success` đọc kết quả
từ Booking. Xem [cách cấu hình VNPay](../../BE/booking-service/A4-VNPAY.md).

Kiểm tra bằng `npm run typecheck`, `npm test`, `npm run lint`.
