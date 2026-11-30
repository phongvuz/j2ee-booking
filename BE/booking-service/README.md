# Booking Service

Service Spring Boot quản lý đơn vé, đặt chỗ và tra cứu ghế đã đặt.

## Yêu cầu
- JDK 17
- Docker Desktop (chạy PostgreSQL)
- IntelliJ IDEA (hoặc dùng `./mvnw` / `mvnw.cmd` có sẵn)

## Chạy lần đầu
Chạy các lệnh từ thư mục `BE/booking-service`.

```sh
# 1. (tuỳ chọn) tạo file cấu hình riêng
cp .env.example .env

# 2. bật PostgreSQL
docker compose up -d

# Cấu hình JWT của dịch vụ xác thực trước khi chạy
export BOOKING_JWT_ISSUER=https://auth.example.com
export BOOKING_JWT_JWKS_URI=https://auth.example.com/.well-known/jwks.json

# 3. chạy ứng dụng (Flyway tự tạo bảng và nạp dữ liệu mẫu)
sh ./mvnw spring-boot:run       # Windows PowerShell: .\mvnw.cmd spring-boot:run
```
Kiểm tra: mở http://localhost:8080/api/v1/health -> `{"status":"UP","service":"booking"}`

Khi chạy cùng service khác đang dùng cổng 8080, đặt biến môi trường `SERVER_PORT` thành cổng trống.

Chạy kiểm thử bằng `sh ./mvnw test` hoặc `.\mvnw.cmd test` trên Windows PowerShell.

## Cấu trúc (chia theo tầng, giống project mẫu CNLT-HD-T7)
```text
src/main/java/com/nhom/booking
├── config/         CorsConfig (sau này thêm SecurityConfig)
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
- Prefix API: `/api/v1/...`
- Lỗi trả về dạng: `{ "status": 404, "error": "Not Found", "message": "...", "details": {...} }`
  - `ResourceNotFoundException` -> 404, `DuplicateResourceException` -> 409, `IllegalArgumentException` -> 400.
- Database do **Flyway** quản lý, Hibernate chỉ `validate`:
  - `V1__create_tables.sql`: bảng; `V2__seed_data.sql`: dữ liệu mẫu (ngày đi chuyến mẫu = hôm nay + 7).
  - Khi đã merge vào `develop` và cả nhóm đã chạy, **không sửa V1/V2 nữa**, hãy tạo `V3__...sql` mới.
  - Muốn nạp lại từ đầu trên máy mình: `docker compose down -v` rồi `docker compose up -d`.
- CORS: mặc định cho phép `http://localhost:3000` (Next.js). Đổi bằng biến `CORS_ALLOWED_ORIGINS`.

## A2 · Quyền đơn và khách vãng lai

Spring Security xác thực `Authorization: Bearer <token>` bằng khóa RS256 từ `BOOKING_JWT_JWKS_URI`. Token cần đúng `BOOKING_JWT_ISSUER`, có hạn và có audience `BOOKING_JWT_AUDIENCE` (mặc định `booking-service`). Với `role=CLIENT`, `sub` là `users.id` của tài khoản trong PostgreSQL. Với `STAFF` hoặc `ADMIN`, `sub` xác định nhân viên xử lý. Trên PowerShell đặt biến theo dạng `$env:BOOKING_JWT_ISSUER = "https://auth.example.com"`.

`OrderController` đọc danh tính từ JWT. `OrderService` lọc lịch sử theo chủ đơn và kiểm tra lại khi xem hoặc hủy. `V3__order_access.sql` cho phép `user_id` rỗng với đơn vãng lai và thêm `processed_by` lưu người xử lý gần nhất. Đơn vãng lai được tra cứu qua PNR và số điện thoại khi khách đăng ký tài khoản sau đó.

Tra cứu nhận số `0` hoặc `+84` và đối chiếu ở cùng dạng. PNR hoặc số điện thoại sai đều trả `404` với cùng thông báo. Mỗi tiến trình giới hạn 20 lượt theo số điện thoại và 60 lượt theo địa chỉ kết nối trong cửa sổ 60 giây. Khi vượt giới hạn, API trả `429` cùng `Retry-After`.

## API Order & Booking (`/api/v1/orders`)
| Method | Đường dẫn | Việc | Ghi chú |
|---|---|---|---|
| GET | `/` | Danh sách, lọc `keyword`, `status`, phân trang `page`, `size` | STAFF hoặc ADMIN |
| GET | `/mine` | Lịch sử của tài khoản đang đăng nhập | CLIENT |
| GET | `/search?pnr=&phone=` | Tra cứu bằng PNR và số điện thoại | Công khai |
| GET | `/{id}` | Chi tiết đơn | Chủ đơn, STAFF hoặc ADMIN |
| POST | `/` | Đặt vé (`tripId`, `customerName`, `customerPhone`, `seats`) | Khách vãng lai hoặc phiên hợp lệ |
| PUT | `/{id}` | Sửa tên, số điện thoại khách | STAFF hoặc ADMIN |
| POST | `/{id}/counter-payments` | Ghi nhận khoản đã thu tại quầy | STAFF hoặc ADMIN |
| DELETE | `/{id}` | Hủy đơn và trả ghế | Chủ đơn, STAFF hoặc ADMIN |

- Tác vụ hết hạn hủy các vé `PENDING` khi đến `expiresAt`. Hạn là 15 phút sau khi đặt hoặc giờ khởi hành, tùy mốc nào đến trước.
- Khóa dòng chuyến và unique index trên các vé còn hiệu lực ngăn đặt trùng ghế.
- `Trip`, `User`, `TripRepository`, `UserRepository` hiện là **bản tạm** của module Order, thay bằng bản của người phụ trách khi họ push.

- `GET /api/v1/trips/{tripId}/booked-seats` (công khai): ghế đã có người đặt của chuyến, dạng `{ "tripId": 3, "bookedSeats": ["1A1"] }`. Frontend dùng để tô xám ghế. `tripId` là **id số trong DB**, không phải mã chuyến `VN03`.
- Mã ghế: `<tầng><hàng><số>`, vd `1A1` = tầng dưới, hàng A, ghế 1 (frontend hiển thị `A1` trong khối "Tầng Dưới").

## A4 · VNPay Sandbox và email vé

Xem cấu hình, API và cách đọc code theo sáu chương trong [A4-VNPAY.md](A4-VNPAY.md).

## A5–A6 · Vé tại quầy và số liệu đơn

Xem hợp đồng API, quy tắc hoàn tiền và cách tính số liệu theo sáu chương trong [A5-A6.md](A5-A6.md).
