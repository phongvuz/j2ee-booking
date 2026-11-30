# Booking Service

Service Spring Boot quản lý đơn vé, đặt chỗ và tra cứu ghế đã đặt.

## Yêu cầu
- JDK 21 trở lên
- Docker Desktop (chạy PostgreSQL)
- IntelliJ IDEA (hoặc dùng `./mvnw` / `mvnw.cmd` có sẵn)

## Chạy chung với Trips, Employees và Dashboard

Xem [BE/README.md](../README.md) để chạy Compose chung, cấu hình JWT và kiểm thử
ba service với PostgreSQL riêng. Cổng Booking mặc định là **8081**.
Flyway V1–V5 chạy trước TripService và Employee Service.

## Chạy riêng
Chạy các lệnh từ thư mục `BE/booking-service`.

```sh
# 1. (tuỳ chọn) tạo file cấu hình riêng
cp .env.example .env

# 2. bật PostgreSQL
docker compose up -d

# 3. chạy ứng dụng (Flyway tự tạo bảng và nạp dữ liệu mẫu)
sh ./mvnw spring-boot:run       # Windows PowerShell: .\mvnw.cmd spring-boot:run
```
Trước `spring-boot:run`, cấu hình `JWT_ISSUER`, `JWT_JWKS_URI` theo README chung.
Kiểm tra: http://localhost:8081/api/v1/health -> `{"status":"UP","service":"booking"}`.

Khi chạy cùng service khác đang dùng cổng 8080, đặt biến môi trường `SERVER_PORT` thành cổng trống.

Chạy kiểm thử bằng `sh ./mvnw test` hoặc `.\mvnw.cmd test` trên Windows PowerShell.

## Cấu trúc (chia theo tầng, giống project mẫu CNLT-HD-T7)
```text
src/main/java/com/nhom/booking
├── config/         CorsConfig, SecurityConfig xác thực JWT
├── controllers/    REST controller, prefix /api/v1/...
├── dtos/           dtos/order, dtos/trip, ...
├── entities/       JPA entity
├── exception/      GlobalExceptionHandler + exception chung
├── interfaces/     IOrder, ITrip, ... (controller chỉ gọi interface)
├── mappers/        entity <-> DTO (class static)
├── repositories/   Spring Data JPA
└── services/       nghiệp vụ, @Transactional
```

## Quy ước chung

Từ migration V3, Booking và TripService cùng dùng bảng `trips` trong một schema PostgreSQL.
Chỉ chuyến `OPEN` chưa khởi hành theo giờ Việt Nam mới nhận đơn. Chuyến demo mặc định là
`DRAFT`; dùng API quản trị của TripService để mở bán. Nếu đã giữ ghế qua TripService,
gửi thêm `holdOwnerToken` của phiên chọn ghế trong body tạo đơn.
Booking lưu mã ghế gốc và giá đơn, giải phóng ghế khi hủy, ghi `refundDue` nếu đơn đã thanh toán.
Hợp đồng vòng đời chuyến và xác nhận chứng từ hoàn tiền nằm trong [README của TripService](../TripService/README.md#b2--vòng-đời-chuyến).
- Prefix API: `/api/v1/...`
- Lỗi trả về dạng: `{ "status": 404, "error": "Not Found", "message": "...", "details": {...} }`
  - `ResourceNotFoundException` -> 404, `DuplicateResourceException` -> 409, `IllegalArgumentException` -> 400.
- Database do **Flyway** quản lý, Hibernate chỉ `validate`:
  - `V1__create_tables.sql`: bảng; `V2__seed_data.sql`: dữ liệu mẫu (ngày đi chuyến mẫu = hôm nay + 7).
  - Khi đã merge vào `develop` và cả nhóm đã chạy, **không sửa V1/V2 nữa**, hãy tạo `V3__...sql` mới.
  - Nâng cấp bằng migration mới và giữ volume hiện có; không reset database để ép khớp schema.
- CORS: mặc định cho phép `http://localhost:3000` (Next.js). Đổi bằng biến `CORS_ALLOWED_ORIGINS`.
- API quản trị và ghi yêu cầu JWT ADMIN audience `booking-service`; Dashboard cần token
  chứa thêm audience Trips/Employees để chuyển tiếp qua các nguồn.
- BFF quản trị kiểm phiên và ánh xạ userId trước khi gọi `/api/v1/orders`.
  Khách dùng JWT CLIENT ở `/api/v1/customer/orders`, không dùng token ADMIN.

## API Order & Booking (`/api/v1/orders`)
| Method | Đường dẫn | Việc | Ghi chú |
|---|---|---|---|
| GET | `/` | Danh sách, lọc `keyword`, `status`, phân trang `page`, `size` | ADMIN |
| GET | `/search?pnr=&phone=` | Tra cứu công khai, cần cả PNR và SĐT | public |
| GET | `/{id}` | Chi tiết đơn | ADMIN/BFF tin cậy |
| POST | `/` | Đặt vé (`tripId`, `userId`, `customerName`, `customerPhone`, `seats`, `holdOwnerToken`) | ADMIN; 201; 409 nếu ghế trùng/đang được giữ |
| PUT | `/{id}` | Sửa tên, SĐT khách | không sửa được đơn đã hủy |
| PATCH | `/{id}/pay` | Xác nhận thanh toán (PENDING -> PAID) | 409 nếu sai trạng thái |
| DELETE | `/{id}` | Hủy đơn (xóa mềm, trả ghế) | 204 |

- Đơn `PENDING` quá `app.order.pending-timeout-minutes` (mặc định 15 phút) sẽ tự hủy, ghế được trả lại.
- Chống đặt trùng ghế: khóa dòng chuyến + `UNIQUE (trip_id, seat_code)` trong database.
- `Trip` và `User` trong Booking chỉ ánh xạ phần dữ liệu mà đơn vé cần dùng; mỗi service
  giữ entity riêng, không gộp hai ứng dụng thành một module để dùng chung class.

- `GET /api/v1/trips/{tripId}/booked-seats` (công khai): ghế đã có người đặt của chuyến, dạng `{ "tripId": 3, "bookedSeats": ["1A1"] }`. Frontend dùng để tô xám ghế. `tripId` là **id số trong DB**, không phải mã chuyến `VN03`.
- Mã ghế: `<tầng><hàng><số>`, vd `1A1` = tầng dưới, hàng A, ghế 1 (frontend hiển thị `A1` trong khối "Tầng Dưới").

## API cho khách đã đăng nhập

AuthService đã phát JWT cho CLIENT và ADMIN. Khách dùng `POST/GET /api/v1/customer/orders`
và `GET/DELETE /api/v1/customer/orders/{id}`. POST nhận tripId, customerName,
customerPhone, seats, holdOwnerToken; server lấy userId từ JWT. ID của người khác
trong body không được dùng để đổi chủ đơn. Xem/hủy đơn của người khác trả 404.
Khách chỉ tự hủy trước giờ xuất bến của chuyến OPEN; các trường hợp khác trả 409.
Khách không được gọi API quản trị hoặc tự ghi nhận thanh toán.
Xem [AuthService](../AuthService/README.md) để cấu hình issuer/JWKS và đăng nhập.

## Thống kê Orders thật

`GET /api/v1/orders/stats?fromInclusive=2026-11-29T17:00:00Z&toExclusive=2026-11-30T17:00:00Z`
yêu cầu JWT ADMIN. Hai cận là Instant UTC theo khoảng [fromInclusive, toExclusive),
tối đa 366 ngày; Dashboard chuyển ngày Việt Nam sang hai cận này trước khi gọi.

- `receivedVnd`: tổng giá đơn ở thời điểm `paid_at`, kể cả đơn đã hủy sau khi thu.
- `refundedVnd`: số tiền có chứng từ hoàn tại `refund_confirmed_at`.
- `revenueVnd = receivedVnd - refundedVnd`; có thể âm trong kỳ chỉ hoàn tiền.
- `ticketsSold`: số **ghế** trên các đơn được thu tiền trong kỳ, không phải số đơn.
- `refundDue`, `amountDue`, `totalUsers`: số dư chờ hoàn/chờ thu và tài khoản hiện tại
  toàn hệ thống, không phải giao dịch phát sinh riêng trong kỳ.
- `daily`, `monthly`: ngày/tháng Việt Nam; bổ sung điểm 0 khi không có phát sinh.
- `recentOrders`: tối đa 6 đơn đặt trong kỳ, sắp theo thời gian rồi ID giảm dần;
  gồm id, PNR, khách, tripId/tripCode, giá, trạng thái, giờ Việt Nam và ghế gốc.

V5 bổ sung `paid_at`. Với dữ liệu cũ không có thời điểm thu, migration dùng thời điểm
đặt theo Việt Nam làm **ước tính lịch sử**, không coi đó là thời điểm thu đã được chứng thực.
Đơn hủy trước V3 có `refund_amount` NULL cần đối soát chứng từ; chưa tự suy ra số tiền
đã hoàn. Những giá trị chưa biết không được cộng vào số tiền thu/hoàn.
Không sửa checksum migration đã áp dụng.

Đọc code từ `stats/OrderStatisticsController` đến `OrderStatisticsService`: SQL gom
giao dịch thu/hoàn theo ngày, Java bổ sung các ngày trống và gom tháng. Toàn bộ response
đọc trong một transaction REPEATABLE_READ để số tổng và chi tiết cùng một ảnh chụp.
