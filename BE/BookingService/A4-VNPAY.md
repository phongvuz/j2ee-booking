# A4 · VNPay Sandbox và email vé

## Chạy thử từ giao diện

1. Đăng ký merchant thử nghiệm để lấy `VNPAY_TMN_CODE` và `VNPAY_HASH_SECRET`.
   Dùng thông tin thẻ thử trong tài liệu Sandbox. [Tài liệu VNPay](https://sandbox.vnpayment.vn/apis/docs/thanh-toan-pay/pay.html)
2. Tạo `BE/.env` từ `BE/.env.example` nếu chưa có. Điền hai biến trên, dùng URL thanh toán
   trong email VNPay cho `VNPAY_PAYMENT_URL` và đặt `VNPAY_RETURN_URL` thành URL trang `/success` của frontend.
   Booking chấp nhận `http://localhost:3000/success` khi chạy cục bộ.
   Nếu merchant yêu cầu HTTPS, dùng địa chỉ HTTPS của frontend.
3. Đăng ký IPN HTTPS công khai trỏ đến `GET /api/v1/payments/vnpay/ipn` của Booking.
   Nếu dùng URL cục bộ cho trình duyệt, IPN vẫn cần địa chỉ công khai để VNPay gửi kết quả.
4. Từ gốc repo chạy `docker compose --env-file BE/.env -f BE/compose.yaml up --build -d`
   và `npm run dev`. Tạo đơn chờ thanh toán cho chuyến còn mở bằng
   [payments.http](http/payments.http). Lấy `tripId` từ `GET http://localhost:8080/api/public/trips`.
5. Mở `http://localhost:3000/payment`. Nhập PNR và số điện thoại đã đặt vé, rồi dùng thẻ thử
   trên VNPay. Khi quay về, trang `/success` hiện trạng thái từ Booking. Bấm **Kiểm tra lại**
   nếu IPN chưa tới.

Next.js gọi Booking ở `http://127.0.0.1:8081` mặc định. Nếu đổi cổng, đặt
`BOOKING_SERVICE_URL` trong môi trường Next.js. Mã merchant và khóa ký chỉ đặt ở Booking.

## Chương 1. Kiến trúc Spring Boot

Spring tạo các bean controller, service và repository. Lombok sinh constructor cho các lớp có `@RequiredArgsConstructor` để Spring inject dependency. `PaymentConfig` đăng ký một `Clock` theo giờ Việt Nam. Spring Boot tự cấu hình JPA, Flyway và `JavaMailSender` từ các starter và cấu hình ứng dụng.

Đặt các biến môi trường trước khi chạy Booking Service. IPN gọi Booking trực tiếp. Return URL mở trang kết quả trên trình duyệt.

| Biến | Giá trị |
| --- | --- |
| `VNPAY_TMN_CODE` | Mã merchant Sandbox |
| `VNPAY_HASH_SECRET` | Khóa ký Sandbox |
| `VNPAY_RETURN_URL` | URL frontend `/success`. Booking cho phép HTTP trên loopback để thử cục bộ. |
| `BOOKING_MAIL_ENABLED` | Đặt `true` để bật gửi thư |
| `BOOKING_MAIL_FROM` | Địa chỉ gửi đã cấu hình trên máy chủ SMTP |
| `BOOKING_SMTP_HOST`, `BOOKING_SMTP_PORT` | Máy chủ SMTP và cổng, mặc định cổng `587` |
| `BOOKING_SMTP_USERNAME`, `BOOKING_SMTP_PASSWORD` | Tài khoản SMTP |
| `BOOKING_SMTP_AUTH`, `BOOKING_SMTP_STARTTLS` | Mặc định `true` |

Khi chạy bằng Docker Compose, điền các biến gửi thư trong `BE/.env` rồi tải lại container `booking`. Với Gmail, dùng `smtp.gmail.com` ở cổng `587`, địa chỉ Gmail làm `BOOKING_SMTP_USERNAME` và `BOOKING_MAIL_FROM`, mật khẩu ứng dụng làm `BOOKING_SMTP_PASSWORD`. Bật `BOOKING_MAIL_ENABLED=true` khi đã điền xong.

## Chương 2. RESTful API

| Yêu cầu | Tác dụng |
| --- | --- |
| `POST /api/v1/orders` | Tạo đơn. Form có thể gửi thêm `customerEmail`. |
| `POST /api/v1/payments/vnpay` | Nhận `pnr`, `phone` và `email` nếu đơn thiếu địa chỉ nhận. Trả `201` với `data.paymentUrl`, `data.reference` và `data.expiresAt`. |
| `GET /api/v1/payments/vnpay/ipn` | Nhận callback do máy chủ VNPay gửi. Chốt đơn khi giao dịch hợp lệ và vé còn khả dụng. |
| `POST /api/v1/payments/vnpay/return` | Nhận phản hồi có chữ ký từ trang quay về. Áp dụng cùng điều kiện chốt đơn như IPN. |
| `GET /api/v1/payments/vnpay/status` | Kiểm tra chữ ký của phản hồi và đọc trạng thái biên nhận. |
| `GET /api/v1/payments/vnpay/return` | Trả hướng dẫn tra cứu nếu merchant dùng URL backend làm đích quay về. |
| `POST /api/v1/orders/{id}/counter-payments` | STAFF hoặc ADMIN ghi khoản đã thu bằng `CASH` hoặc `BANK_TRANSFER`. Thay đường dẫn `/pay` cũ. |
| `GET /api/v1/payments/review?page=0&size=10` | STAFF hoặc ADMIN xem các khoản cần đối soát. |

Khách nhập email khi đặt đơn hoặc trong checkout đầu tiên. Java giữ email đã lưu trên đơn. Form có thông tin hồ sơ có thể điền sẵn vào ô email để khách xác nhận. Thử các yêu cầu bằng [payments.http](http/payments.http).

Form Next.js gửi PNR, số điện thoại và email đến route handler cùng origin, rồi chuyển trình duyệt
tới URL VNPay do Booking tạo. Khi khách quay về `/success`, Next.js chuyển phản hồi đã ký đến Booking
để tự động chốt đơn, sau đó mở `/success/result` để hiển thị trạng thái biên nhận.

## Chương 3. Validate Data, Enum và Response

`@Valid` kiểm tra DTO có `@NotBlank`, `@Size` và `@Email`. Checkout giới hạn lượt theo số điện thoại chuẩn hóa, tra cứu giới hạn theo PNR, và cả hai dùng chung giới hạn theo địa chỉ kết nối. `PaymentMethod`, `PaymentReceipt.Status` và `TicketEmail.Status` mô tả trạng thái trong code và database.

API thanh toán trả `{status, data}` khi thành công. IPN trả đúng giao thức VNPay với `RspCode` và `Message`. Backend lấy giá từ đơn, lưu số gửi sang VNPay theo quy ước VND nhân 100. Checkout và IPN cùng đọc hạn `expiresAt` của đơn. [Đặc tả VNPay Sandbox](https://sandbox.vnpayment.vn/apis/docs/thanh-toan-pay/pay.html)

## Chương 4. Xử lý ngoại lệ

`GlobalExceptionHandler` xử lý tập trung dữ liệu sai, đơn thiếu và xung đột trạng thái. IPN trả mã giao thức riêng cho sai chữ ký, không tìm thấy mã, sai số tiền hoặc đã ghi nhận. Lỗi nội bộ trả `99` để VNPay có thể gửi lại. Khi SMTP lỗi, bộ gửi ghi `RETRY`, số lần thử và thời điểm thử tiếp theo. Đơn đã chốt giữ trạng thái thanh toán.

## Chương 5. Lombok và MapStruct

Entity dùng Lombok cho getter và constructor. `OrderMapper` dùng MapStruct để ánh xạ entity sang DTO, gồm trường ghế, thông tin chuyến và `expiresAt`. Maven sinh `OrderMapperImpl` khi biên dịch. DTO công khai không chứa email.

## Chương 6. JPA và Hibernate

Flyway V4 thêm hạn thanh toán, lần tạo checkout, biên nhận tiền và hàng đợi thư. Booking khóa dòng đơn bằng `PESSIMISTIC_WRITE` khi chốt giao dịch. Khóa chính biên nhận theo mã giao dịch VNPay chặn ghi lặp khi IPN và phản hồi từ trang quay về đến cùng lúc. Giao dịch mới đến sau hạn, sau khi hủy hoặc sau khi đơn đã chốt được đưa vào `REVIEW`. Đơn quá hạn được trả ghế.

Nhân viên dùng `GET /api/v1/payments/ledger` để xem biên nhận. Với khoản `REVIEW`, hoàn tiền trong cổng VNPay, rồi gọi `PUT /api/v1/payments/review/{id}/refund` với `reference` và `actuallyRefunded: true`. Hệ thống lưu `REFUNDED`, chứng từ, thời điểm và người xử lý. Lặp lại cùng chứng từ giữ nguyên kết quả.

Giao dịch chốt đơn lưu email dạng `PENDING` cùng biên nhận. Tác vụ SMTP chỉ thấy email đã commit, khóa bản ghi khi gửi và đổi thành `SENT` hoặc `RETRY`. SMTP có thể gửi lặp nếu tiến trình mất kết nối sau khi máy chủ đã nhận thư nhưng trước khi lưu `SENT`.

### Gửi email vé qua Kafka

Booking dùng bảng `ticket_emails` làm outbox cho cả thanh toán VNPay và thu tiền tại quầy khi đơn có email. Sau khi giao dịch thanh toán commit, Booking phát mã đơn làm cả key và value (chuỗi) lên topic `booking.ticket-email.v1`. Nhóm consumer `booking-ticket-mailer-v1` lấy nội dung thư từ PostgreSQL rồi gửi qua SMTP. Địa chỉ email và nội dung vé ở trong database.

Khi Kafka chưa xác nhận ghi, bản ghi vẫn chờ lần phát tiếp theo. Nếu đã phát mà sau 10 phút thư vẫn chưa được xử lý, Booking có thể phát lại. Consumer khóa bản ghi theo mã đơn và bỏ qua thư đã `SENT`. Khi SMTP lỗi, Booking ghi `RETRY` và lên lịch thử lại sau 1 đến 30 phút tùy số lần gửi.

Để chạy trên máy phát triển, đặt `BOOKING_KAFKA_ENABLED=true`, `BOOKING_MAIL_ENABLED=true` và điền cấu hình SMTP trong `BE/.env`. Từ gốc repo chạy:

```powershell
docker compose --env-file BE/.env -f BE/compose.yaml up -d --build
```

Compose dùng một broker Kafka cho phát triển. Booking kết nối qua `kafka:29092`; công cụ trên máy host dùng `localhost:9092` (hoặc cổng `KAFKA_PORT`). Khi chạy Booking bằng Maven, đặt `KAFKA_BOOTSTRAP_SERVERS` trỏ tới broker. Đặt `BOOKING_KAFKA_ENABLED=false` để dùng tác vụ gửi SMTP trực tiếp. `BOOKING_MAIL_ENABLED=false` giữ thư chờ trong database.

**Kiểm thử tích hợp** yêu cầu Java, Maven, Node.js, PostgreSQL và JAR của bốn service trong thư mục `target` tương ứng. Có thể tạo các JAR lần đầu bằng `node BE/tests/integration.cjs`. Từ gốc repo, chạy hai lệnh sau để đóng gói Booking mới và chạy luồng Kafka trên broker KRaft, database và SMTP thử riêng:

```powershell
mvn -f BE/booking-service/pom.xml clean package
mvn -f BE/booking-service/pom.xml "-Dtest=TicketEmailKafkaIT" test
```

Chạy kiểm thử từ thư mục service.

```powershell
.\mvnw.cmd test
```

Từ gốc repo, chạy `node BE/tests/integration.cjs` để kiểm thử checkout, chữ ký, IPN lặp
và trang quay về ở cấp API. Bộ test ký callback bằng khóa giả lập và dùng PostgreSQL thử riêng.
