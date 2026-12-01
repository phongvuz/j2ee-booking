# Backend Spring Boot

Java 21+, Maven 3.9+, PostgreSQL 17+; bộ kiểm thử tích hợp cần Node.js 20+.
Bốn ứng dụng dùng chung một database PostgreSQL để giao dịch đặt vé và khóa phân công
cùng nhìn thấy một dòng dữ liệu. Migration tập trung tại Booking; Auth và Booking cùng đọc lịch sử V1–V12.
Ứng dụng hạ tầng thứ năm là [Eureka Server](EurekaServer/README.md), đăng ký và tìm
service theo tên; registry không dùng database.

## Chạy cả hệ thống bằng Compose

Từ thư mục `BE`:

```powershell
if (!(Test-Path .env)) { Copy-Item .env.example .env }
# Điền AUTH_ADMIN_USERNAME/PASSWORD/EMAIL trong .env trước khi chạy.
docker compose --env-file .env -f compose.yaml up --build -d
docker compose -f compose.yaml ps
$login = Invoke-RestMethod http://localhost:8090/api/auth/login -Method Post -ContentType 'application/json' -Body '{"username":"<admin>","password":"<mat-khau>"}'
$token = $login.accessToken
Invoke-RestMethod http://localhost:8082/dashboard/stats -Headers @{Authorization="Bearer $token"}
```

Compose khởi động Eureka/PostgreSQL, Auth chạy migration/phát JWKS rồi Booking, Trips và Employees
khởi động. AuthService thật thay bộ local-auth; không có mật khẩu ADMIN mặc định.
Mở `http://localhost:8761` để xem bốn service `UP`. Dashboard tìm Booking/Trip qua
Eureka; JWT và các URL frontend vẫn giữ cấu hình xác thực/HTTP riêng.
Giữ volume database và auth_keys khi nâng cấp. Cấu hình Google, JWT và API đăng nhập:
[AuthService README](AuthService/README.md).

| Dịch vụ | Máy cá nhân | URL trong mạng Compose |
| --- | --- | --- |
| Trip + Bus | http://localhost:8080 | `http://trips:8080` |
| Booking + Orders | http://localhost:8081 | `http://booking:8081` |
| Employee + Dashboard | http://localhost:8082 | `http://employees:8082` |
| Auth + JWKS | http://localhost:8090 | `http://auth:8090/.well-known/jwks.json` |
| Eureka Registry | http://localhost:8761 | `http://eureka:8761/eureka/` |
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
# Dùng registry khi chạy Maven (Compose đã bật sẵn):
$env:EUREKA_ENABLED = 'true'
$env:EUREKA_SERVER_URL = 'http://localhost:8761/eureka/'
# Để trống hai URL này để Dashboard tìm nguồn qua Eureka.
$env:DASHBOARD_ORDERS_STATS_URL = ''
$env:DASHBOARD_BUSES_STATS_URL = ''
```

Chạy `mvn -f BE/EurekaServer/pom.xml spring-boot:run` từ gốc repo trong terminal riêng.
Khi không dùng registry, đặt `EUREKA_ENABLED=false` và chỉ định nguồn Dashboard:

```powershell
$env:DASHBOARD_ORDERS_STATS_URL = 'http://localhost:8081/api/v1/orders/stats'
$env:DASHBOARD_BUSES_STATS_URL = 'http://localhost:8080/api/buses/stats'
```

Mở bốn terminal đã nhận các biến trên. Cấu hình tài khoản bootstrap theo
[AuthService README](AuthService/README.md), rồi chạy `mvn spring-boot:run` tại
`AuthService` trước. Khi Auth sẵn sàng, chạy lần lượt `booking-service`, `TripService`,
`employee-service`. Auth, Trip, Booking và Employee dùng cổng mặc định lần lượt
8090, 8080, 8081 và 8082; có thể đổi bằng `SERVER_PORT` trong từng terminal.

## Xác thực giữa các dịch vụ

JWT RS256 phải có `iss`, `sub`, `exp`, `aud` và `role` phù hợp quyền gọi API. Mỗi API kiểm audience
của chính nó: `trip-service`, `employee-service`, `booking-service`.
Dashboard chuyển tiếp JWT ADMIN đang gọi nó sang hai nguồn HTTP; vì vậy token cho
Dashboard cần cả ba audience. Token chỉ có audience Employees vẫn vào được Employees
nhưng Dashboard trả 503 khi nguồn từ chối token. Không tắt kiểm audience để ghép dịch vụ.

API tìm chuyến, ghế đã đặt, tra cứu PNR + điện thoại và tạo đơn vãng lai mở công khai.
Booking phân quyền CLIENT, STAFF, ADMIN bằng JWT. Đăng ký tạo CLIENT. ADMIN đổi CLIENT ↔ STAFF trong màn Quản lý tài khoản. Các API chuyến/xe quản trị, nhân sự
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

## Auth và kiểm thử sau khi ghép main

Đặt BOOKING_JWT_ISSUER/TRIP_JWT_ISSUER/EMPLOYEE_JWT_ISSUER là `http://localhost:8090`
và JWKS URI là `http://localhost:8090/.well-known/jwks.json` khi chạy Maven. Khởi động
AuthService trước ba service còn lại. ADMIN có cả quyền STAFF trên Booking; các route
VNPay, SMTP, đơn vãng lai và quyền chủ đơn của main được giữ nguyên. URL khách cũ
`/api/v1/customer/orders` vẫn hoạt động qua cùng nghiệp vụ Booking mới.

`node BE/tests/integration.cjs` kiểm Booking/VNPay/SMTP/Trip/Employee.
`node BE/tests/auth-integration.cjs` kiểm Auth/Google/JWT và URL khách với bốn service.
Thêm `--eureka` để build/chạy cả registry và kiểm tra Dashboard tìm nguồn qua tên service,
bốn đăng ký `UP`, health và nguồn `OUT_OF_SERVICE` trả 503.
Sau khi build frontend, thêm `--web` để kiểm callback Google, cookie, giữ ghế, đặt vé, thanh toán và đối soát qua Next.js.
Cả hai dùng PostgreSQL thử riêng; `--no-build` dùng JAR đã build.

Auth dùng V11 để không trùng V6 dashboard của main. Database đã chạy V3–V6 từ nhánh
Auth/Trip cũ cần đối chiếu lịch sử và schema trước khi nâng cấp; không reset/repair
hay sửa checksum một cách tự động. Việc ghép Git này không sửa database đang dùng.
