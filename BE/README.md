# Backend Spring Boot

Java 21+, Maven 3.9+, PostgreSQL 17+; bộ kiểm thử tích hợp cần Node.js 20+.
Ba ứng dụng dùng chung một database PostgreSQL để giao dịch đặt vé và khóa phân công
cùng nhìn thấy một dòng dữ liệu. Flyway của Booking sở hữu migration V1–V9.

## Chạy cả hệ thống bằng Compose

Từ thư mục `BE`:

```powershell
docker compose --env-file .env.example -f compose.yaml up --build -d
docker compose -f compose.yaml ps
$token = docker compose -f compose.yaml exec -T local-auth node local-auth.cjs token ADMIN
Invoke-RestMethod http://localhost:8082/dashboard/stats -Headers @{Authorization="Bearer $token"}
```

Compose chờ PostgreSQL rồi Booking chạy Flyway xong mới khởi động Trips và Employees.
`local-auth` là bộ phát khóa **chỉ dùng phát triển**, token có hạn 1 giờ, khóa đổi sau
khi container khởi động lại. Không có endpoint phát token công khai. Khi triển khai,
thay issuer/JWKS bằng dịch vụ Auth thật; không triển khai container thử nghiệm này.
Không xóa volume khi nâng cấp database đang có dữ liệu.

| Dịch vụ | Máy cá nhân | URL trong mạng Compose |
| --- | --- | --- |
| Trip + Bus | http://localhost:8080 | `http://trips:8080` |
| Booking + Orders | http://localhost:8081 | `http://booking:8081` |
| Employee + Dashboard | http://localhost:8082 | `http://employees:8082` |
| JWKS thử nghiệm | http://localhost:8090/jwks.json | `http://local-auth:8090/jwks.json` |
| PostgreSQL | `localhost:5433`, DB/user `booking` | `postgres:5432` |

Các cổng và mật khẩu phát triển có thể đổi trong `.env.example` hoặc file `.env` riêng.
Compose chỉ công bố cổng trên loopback của máy cá nhân.

## Chạy bằng Maven

Khởi động PostgreSQL và tạo database `booking`. Khai báo:

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5432/booking'
$env:DB_USERNAME = 'booking'
$env:DB_PASSWORD = '<mat-khau>'
$env:SPRING_DATASOURCE_URL = $env:DB_URL
$env:DB_USERNAME_LOCAL = $env:DB_USERNAME
$env:DB_PASSWORD_LOCAL = $env:DB_PASSWORD
$env:BOOKING_JWT_ISSUER = '<issuer>'
$env:BOOKING_JWT_JWKS_URI = '<JWKS URL>'
$env:TRIP_JWT_ISSUER = '<issuer>'
$env:TRIP_JWT_JWKS_URI = '<JWKS URL>'
$env:EMPLOYEE_JWT_ISSUER = $env:TRIP_JWT_ISSUER
$env:EMPLOYEE_JWT_JWKS_URI = $env:TRIP_JWT_JWKS_URI
$env:DASHBOARD_ORDERS_STATS_URL = 'http://localhost:8081/api/v1/orders/stats'
$env:DASHBOARD_BUSES_STATS_URL = 'http://localhost:8080/api/buses/stats'
```

Mở ba terminal đã nhận các biến trên. Chạy `mvn spring-boot:run` lần lượt tại
`booking-service`, `TripService`, `employee-service`. Chỉ đặt `SERVER_PORT=8081` trong terminal Booking.
Trip và Employee dùng cổng mặc định 8080 và 8082.

## Xác thực giữa các dịch vụ

JWT RS256 phải có `iss`, `sub`, `exp`, `aud` và `role: ADMIN`. Mỗi API kiểm audience
của chính nó: `trip-service`, `employee-service`, `booking-service`.
Dashboard chuyển tiếp JWT ADMIN đang gọi nó sang hai nguồn HTTP; vì vậy token cho
Dashboard cần cả ba audience. Token chỉ có audience Employees vẫn vào được Employees
nhưng Dashboard trả 503 khi nguồn từ chối token. Không tắt kiểm audience để ghép dịch vụ.

API tìm chuyến, ghế đã đặt, tra cứu PNR + điện thoại và tạo đơn vãng lai mở công khai.
Booking phân quyền CLIENT, STAFF, ADMIN bằng JWT. Các API chuyến/xe quản trị, nhân sự
và Dashboard yêu cầu ADMIN. Với CLIENT, claim sub là ID số của tài khoản.

## Kiểm thử tích hợp

```powershell
# PostgreSQL binaries có sẵn trong PATH, hoặc khai báo thư mục cài đặt:
$env:PG_BIN = 'C:/Program Files/PostgreSQL/18/bin'
node BE/tests/integration.cjs
```

Lệnh `node` trên chạy từ **gốc repo**. Nó tạo PostgreSQL mới trong
`.local-integration/<thoi-diem>/`, dùng cổng trống, build/test ba service, khởi động
các JAR thật và ký JWT thử bằng khóa RSA mới. Không dùng database ứng dụng.
Khi kết thúc, script dừng các service và PostgreSQL; giữ log/database thử để đối chiếu.
`--no-build` dùng JAR đã build khi chỉ cần chạy lại bộ HTTP.

Các ca kiểm tra gồm công khai/quản trị; giữ ghế; giá chốt khi đặt; tương thích sơ đồ;
hoàn tiền; chồng lịch xe/tài xế; hai khoảng tiếp giáp; xuất bến sau xác nhận hoàn thành;
mở bán đồng thời với nghỉ phép/đổi vai trò/bảo dưỡng; cận UTC của ngày Việt Nam;
thống kê ngày/tháng, kỳ rỗng, nguồn lỗi/timeout/redirect/dữ liệu lỗi.

## Tổ chức mã nguồn

Java chia theo nghiệp vụ trong từng ứng dụng. Mỗi nghiệp vụ có các thư mục
`controller`, `dto`, `entity`, `mapper`, `repository`, `service` khi có mã tương ứng.
`common` chứa DTO/lỗi dùng chung và `config` chứa cấu hình ứng dụng.

- TripService gồm `trip`, `bus`.
- Booking gồm `order`, `payment`, `trip`.
- Employee gồm `employee`, `dashboard`.

V1–V6 giữ lịch sử Flyway của Booking. V7–V9 dành cho vòng đời chuyến, điều phối và
thời điểm thu tiền cũ. Database từng chạy migration Trips đánh số V3–V5 từ nhánh
cũ cần kế hoạch nâng cấp riêng trước khi chạy schema hợp nhất.

## Hướng dẫn đọc code

Bắt đầu từ controller → DTO request → service → repository → entity. Controller xử lý
HTTP; service quyết định nghiệp vụ và đặt `@Transactional`; repository truy vấn dữ liệu.
Các câu SQL ở `DispatchService` dùng khóa `FOR UPDATE` trên xe rồi nhân viên trước
khi kiểm lịch. Employee và Bus cũng khóa chính những dòng đó trước khi đổi trạng thái.
Vì thế hai request chạy đồng thời không thể cùng chấp nhận một phân công không hợp lệ.

- [Chuyến và xe](TripService/README.md)
- [Đơn vé và thống kê Orders](booking-service/README.md)
- [Nhân sự và Dashboard](employee-service/README.md)
- [Hợp đồng bàn giao FE](docs/fe-handoff.md)
- [Bảng nghiệm thu B1–B6](docs/acceptance.md)
