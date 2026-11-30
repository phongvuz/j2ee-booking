# Backend Spring Boot

Java 21+, Maven 3.9+, PostgreSQL 17+; bộ kiểm thử tích hợp cần Node.js 20+.
Ba ứng dụng dùng chung một database PostgreSQL để giao dịch đặt vé và khóa phân công
cùng nhìn thấy một dòng dữ liệu. Flyway của Booking sở hữu migration V1–V5.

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
$env:TRIP_JWT_ISSUER = '<issuer>'
$env:TRIP_JWT_JWKS_URI = '<JWKS URL>'
$env:EMPLOYEE_JWT_ISSUER = $env:TRIP_JWT_ISSUER
$env:EMPLOYEE_JWT_JWKS_URI = $env:TRIP_JWT_JWKS_URI
$env:DASHBOARD_ORDERS_STATS_URL = 'http://localhost:8081/api/v1/orders/stats'
$env:DASHBOARD_BUSES_STATS_URL = 'http://localhost:8080/api/buses/stats'
```

Mở ba terminal đã nhận các biến trên, lần lượt chạy `mvn spring-boot:run` tại
`booking-service`, `TripService`, `employee-service`. Cổng mặc định là 8081, 8080, 8082.
Booking cũng nhận `JWT_ISSUER`/`JWT_JWKS_URI` nếu muốn cấu hình độc lập.
Không trộn database MySQL của FE với database PostgreSQL này.

## Xác thực giữa các dịch vụ

JWT RS256 phải có `iss`, `sub`, `exp`, `aud` và `role: ADMIN`. Mỗi API kiểm audience
của chính nó: `trip-service`, `employee-service`, `booking-service`.
Dashboard chuyển tiếp JWT ADMIN đang gọi nó sang hai nguồn HTTP; vì vậy token cho
Dashboard cần cả ba audience. Token chỉ có audience Employees vẫn vào được Employees
nhưng Dashboard trả 503 khi nguồn từ chối token. Không tắt kiểm audience để ghép dịch vụ.

Chỉ API tìm chuyến công khai, ghế đã đặt, tra cứu PNR + điện thoại và health của Booking
không cần ADMIN. API ghi Orders hiện là hợp đồng cho BFF tin cậy: BFF phải kiểm phiên,
quyền sở hữu và ánh xạ user trước khi gửi `userId`. Chưa cung cấp endpoint cho khách
gửi trực tiếp JWT CLIENT để tự chỉ định user khác.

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

## Hướng dẫn đọc code

Bắt đầu từ controller → DTO request → service → repository → entity. Controller xử lý
HTTP; service quyết định nghiệp vụ và đặt `@Transactional`; repository truy vấn dữ liệu.
Các câu SQL ở `DispatchService` dùng khóa `FOR UPDATE` trên xe rồi nhân viên trước
khi kiểm lịch. Employee và Bus cũng khóa chính những dòng đó trước khi đổi trạng thái.
Vì thế hai request chạy đồng thời không thể cùng chấp nhận một phân công không hợp lệ.

- [Chuyến và xe](TripService/README.md)
- [Đơn vé và thống kê Orders](booking-service/README.md)
- [Nhân sự và Dashboard](employee-service/README.md)
- [Hợp đồng bàn giao FE và đối chiếu Prisma](docs/fe-handoff.md)
- [Bảng nghiệm thu B1–B6](docs/acceptance.md)
