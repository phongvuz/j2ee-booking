# Backend Spring Boot

Java 21+, Maven 3.9+, PostgreSQL 17+; bộ kiểm thử tích hợp cần Node.js 20+.
Auth, Trip, Booking và Employee mỗi ứng dụng sở hữu một database PostgreSQL.
Mỗi service chạy Flyway với migration của chính nó trong `src/main/resources/db/owned`.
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

Compose khởi động Eureka và bốn PostgreSQL. Từng ứng dụng tự chạy migration trước khi phục vụ API.
AuthService phát JWT/JWKS cho ba service nghiệp vụ.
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
| PostgreSQL Booking | `localhost:5433/booking_db` | `booking-db:5432` |
| PostgreSQL Auth | `localhost:5434/auth_db` | `auth-db:5432` |
| PostgreSQL Trip | `localhost:5435/trip_db` | `trip-db:5432` |
| PostgreSQL Employee | `localhost:5436/employee_db` | `employee-db:5432` |

Các cổng và mật khẩu phát triển có thể đổi trong `.env.example` hoặc file `.env` riêng.
Compose chỉ công bố cổng trên loopback của máy cá nhân.

## Chạy bằng Maven

Tạo bốn database và user riêng như trong bảng ở trên, hoặc chỉ chạy bốn container DB:

```powershell
docker compose --env-file BE/.env -f BE/compose.yaml up -d auth-db trip-db booking-db employee-db
```

Đặt cùng một `INTERNAL_SERVICE_TOKEN` trong bốn terminal chạy Java. Các base URL nội bộ
mặc định trỏ về localhost và có thể đổi qua `AUTH_INTERNAL_URL`, `TRIP_INTERNAL_URL`,
`BOOKING_INTERNAL_URL`, `EMPLOYEE_INTERNAL_URL`. Giữ cấu hình JWT trỏ đến Auth.
Đặt `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` cho Auth/Trip/Employee. Riêng Booking
đọc `SPRING_DATASOURCE_URL`, `DB_USERNAME_LOCAL`, `DB_PASSWORD_LOCAL`.

| Terminal | JDBC URL | User Compose |
| --- | --- | --- |
| Auth | `jdbc:postgresql://localhost:5434/auth_db` | `auth_app` |
| Trip | `jdbc:postgresql://localhost:5435/trip_db` | `trip_app` |
| Booking | `jdbc:postgresql://localhost:5433/booking_db` | `booking_app` |
| Employee | `jdbc:postgresql://localhost:5436/employee_db` | `employee_app` |

Nếu chạy Eureka theo [hướng dẫn](EurekaServer/README.md), bật `EUREKA_ENABLED=true`
ở các terminal Java. Khi chạy không có Eureka, đặt `DASHBOARD_ORDERS_STATS_URL=http://localhost:8081/api/v1/orders/stats`
và `DASHBOARD_BUSES_STATS_URL=http://localhost:8080/api/buses/stats` cho Employee.

Xem [kiến trúc database và cách chép dữ liệu cũ](db/README.md).

## Xác thực giữa các dịch vụ

JWT RS256 phải có `iss`, `sub`, `exp`, `aud` và `role` phù hợp quyền gọi API. Mỗi API kiểm audience
của chính nó: `trip-service`, `employee-service`, `booking-service`.
Dashboard chuyển tiếp JWT ADMIN đang gọi nó sang hai nguồn HTTP; vì vậy token cho
Dashboard cần cả ba audience. Token chỉ có audience Employees vẫn vào được Employees
nhưng Dashboard trả 503 khi nguồn từ chối token. Không tắt kiểm audience để ghép dịch vụ.

API tìm chuyến, ghế đã đặt, tra cứu trạng thái vé theo PNR và tạo đơn vãng lai mở công khai.
Booking phân quyền CLIENT, STAFF, ADMIN bằng JWT. Đăng ký tạo CLIENT. ADMIN đổi CLIENT ↔ STAFF trong màn Quản lý tài khoản. Các API chuyến/xe quản trị, nhân sự
và Dashboard yêu cầu ADMIN. Với CLIENT, claim sub là ID số của tài khoản.

## Kiểm thử tích hợp

```powershell
# PostgreSQL binaries có sẵn trong PATH, hoặc khai báo thư mục cài đặt:
$env:PG_BIN = 'C:/Program Files/PostgreSQL/18/bin'
node BE/tests/integration.cjs
```

Lệnh `node` trên chạy từ **gốc repo**. Nó tạo một cụm PostgreSQL thử với bốn DB và bốn user trong
`.local-integration/<thoi-diem>/`, dùng cổng trống, build/test bốn service, khởi động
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

- AuthService gồm `account` cho đăng nhập, token, quản trị và tra cứu tài khoản.
  `account/google` xử lý callback OAuth, `common/exception` xử lý lỗi HTTP.
- TripService gồm `trip`, `bus`.
- Booking gồm `order`, `payment`, `trip`.
- Employee gồm `employee`, `dashboard`.

EurekaServer chạy registry. `internal-http` là thư viện HTTP dùng chung được biên dịch vào
các service. Hai thành phần hạ tầng này có cấu trúc riêng theo nhiệm vụ.

SQL của database dùng chung cũ được lưu ở `db/legacy/migration` để tra cứu và kiểm thử.
Schema mới khởi tạo vào bốn volume mới. [Quy trình chuyển dữ liệu](db/README.md).

## Hướng dẫn đọc code

Bắt đầu từ controller → DTO request → service → repository → entity. Controller xử lý
HTTP; service quyết định nghiệp vụ và đặt `@Transactional`; repository truy vấn dữ liệu.
Booking ghi ghế và đơn trong một giao dịch. Khi cần ngăn thay đổi lịch chuyến hoặc
hồ sơ tài xế trong lúc ghi, service giữ khóa qua API nội bộ tới lúc giao dịch kết thúc.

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

Kiểm thử dùng bốn database mới trên PostgreSQL riêng. Xem [cách chuyển database cũ](db/README.md).
