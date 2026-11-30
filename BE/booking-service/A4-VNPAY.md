# A4 · VNPay Sandbox và email vé

## Chương 1. Kiến trúc Spring Boot

Spring tạo các bean controller, service và repository. Lombok sinh constructor cho các lớp có `@RequiredArgsConstructor` để Spring inject dependency. `PaymentConfig` đăng ký một `Clock` theo giờ Việt Nam. Spring Boot tự cấu hình JPA, Flyway và `JavaMailSender` từ các starter và cấu hình ứng dụng.

Đặt các biến môi trường trước khi chạy Booking Service. Dùng thông tin merchant từ VNPay Sandbox và đăng ký URL IPN HTTPS công khai trỏ tới `/api/v1/payments/vnpay/ipn`. Có thể dùng `/api/v1/payments/vnpay/return` làm đích trình duyệt.

| Biến | Giá trị |
| --- | --- |
| `VNPAY_TMN_CODE` | Mã merchant Sandbox |
| `VNPAY_HASH_SECRET` | Khóa ký Sandbox |
| `VNPAY_RETURN_URL` | URL HTTPS để trình duyệt quay về |
| `BOOKING_MAIL_ENABLED` | Đặt `true` để bật gửi thư |
| `BOOKING_MAIL_FROM` | Địa chỉ gửi đã cấu hình trên máy chủ SMTP |
| `BOOKING_SMTP_HOST`, `BOOKING_SMTP_PORT` | Máy chủ SMTP và cổng, mặc định cổng `587` |
| `BOOKING_SMTP_USERNAME`, `BOOKING_SMTP_PASSWORD` | Tài khoản SMTP |
| `BOOKING_SMTP_AUTH`, `BOOKING_SMTP_STARTTLS` | Mặc định `true` |

## Chương 2. RESTful API

| Yêu cầu | Tác dụng |
| --- | --- |
| `POST /api/v1/orders` | Tạo đơn. Form có thể gửi thêm `customerEmail`. |
| `POST /api/v1/payments/vnpay` | Nhận `pnr`, `phone` và `email` nếu đơn thiếu địa chỉ nhận. Trả `201` với `data.paymentUrl`, `data.reference` và `data.expiresAt`. |
| `GET /api/v1/payments/vnpay/ipn` | Nhận callback do máy chủ VNPay gửi. IPN thành công chốt đơn khi đủ điều kiện. |
| `GET /api/v1/payments/vnpay/return` | Trình duyệt quay về. Khách tra cứu đơn với PNR và số điện thoại để xem trạng thái thật. |
| `POST /api/v1/orders/{id}/counter-payments` | STAFF hoặc ADMIN ghi khoản đã thu bằng `CASH` hoặc `BANK_TRANSFER`. Thay đường dẫn `/pay` cũ. |
| `GET /api/v1/payments/review?page=0&size=10` | STAFF hoặc ADMIN xem các khoản cần đối soát. |

Khách nhập email khi đặt đơn hoặc trong checkout đầu tiên. Java giữ email đã lưu trên đơn. Form có thông tin hồ sơ có thể điền sẵn vào ô email để khách xác nhận. Thử các yêu cầu bằng [payments.http](http/payments.http).

Luồng trong tài liệu áp dụng cho đơn PostgreSQL của Booking Service. FE Next.js hiện đặt đơn trực tiếp vào MySQL và cần nối sang API Java để giao diện hiện tại sử dụng luồng này.

## Chương 3. Validate Data, Enum và Response

`@Valid` kiểm tra DTO có `@NotBlank`, `@Size` và `@Email`. Tra cứu và checkout dùng chung giới hạn lượt theo số điện thoại chuẩn hóa và địa chỉ kết nối. `PaymentMethod`, `PaymentReceipt.Status` và `TicketEmail.Status` mô tả trạng thái trong code và database.

API thanh toán trả `{status, data}` khi thành công. IPN trả đúng giao thức VNPay với `RspCode` và `Message`. Backend lấy giá từ đơn, lưu số gửi sang VNPay theo quy ước VND nhân 100. Checkout và IPN cùng đọc hạn `expiresAt` của đơn. [Đặc tả VNPay Sandbox](https://sandbox.vnpayment.vn/apis/docs/thanh-toan-pay/pay.html)

## Chương 4. Xử lý ngoại lệ

`GlobalExceptionHandler` xử lý tập trung dữ liệu sai, đơn thiếu và xung đột trạng thái. IPN trả mã giao thức riêng cho sai chữ ký, không tìm thấy mã, sai số tiền hoặc đã ghi nhận. Lỗi nội bộ trả `99` để VNPay có thể gửi lại. Khi SMTP lỗi, bộ gửi ghi `RETRY`, số lần thử và thời điểm thử tiếp theo. Đơn đã chốt giữ trạng thái thanh toán.

## Chương 5. Lombok và MapStruct

Entity dùng Lombok cho getter và constructor. `OrderMapper` dùng MapStruct để ánh xạ entity sang DTO, gồm trường ghế, thông tin chuyến và `expiresAt`. Maven sinh `OrderMapperImpl` khi biên dịch. DTO công khai không chứa email.

## Chương 6. JPA và Hibernate

Flyway V4 thêm hạn thanh toán, lần tạo checkout, biên nhận tiền và hàng đợi thư. IPN khóa dòng đơn bằng `PESSIMISTIC_WRITE`. Khóa chính biên nhận theo mã giao dịch VNPay chặn ghi lặp. Nếu nhận tiền sau hạn, sau khi hủy hoặc sau khi đơn đã chốt, biên nhận vào `REVIEW`. Đơn quá hạn được trả ghế và IPN muộn không bán lại ghế cho đơn cũ.

Giao dịch chốt đơn lưu email dạng `PENDING` cùng biên nhận. Tác vụ SMTP chỉ thấy email đã commit, khóa bản ghi khi gửi và đổi thành `SENT` hoặc `RETRY`. SMTP có thể gửi lặp nếu tiến trình mất kết nối sau khi máy chủ đã nhận thư nhưng trước khi lưu `SENT`.

Chạy kiểm thử từ thư mục service.

```powershell
.\mvnw.cmd test
```
