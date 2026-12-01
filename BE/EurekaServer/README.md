# Eureka Server

Eureka là danh bạ service: mỗi ứng dụng đăng ký tên, địa chỉ và cổng; ứng dụng khác
tìm địa chỉ qua tên đó. Registry không chứa dữ liệu đặt vé, không dùng database và
không thay API Gateway. Frontend tiếp tục gọi API như hiện tại.

| Ứng dụng | Tên đăng ký | Cổng mặc định |
| --- | --- | --- |
| AuthService | `auth-service` | 8090 |
| TripService | `trip-service` | 8080 |
| booking-service | `booking-service` | 8081 |
| employee-service | `employee-service` | 8082 |

Eureka hiển thị tên dưới dạng chữ hoa. Bản thân registry không đăng ký vào chính nó.

## Chạy bằng Compose

Từ gốc repo, dùng file `.env` đã điền cấu hình theo [BE README](../README.md):

```powershell
docker compose --env-file BE/.env -f BE/compose.yaml up --build -d
```

Mở `http://localhost:8761`. Chờ bốn service xuất hiện với trạng thái `UP`.
API registry: `GET http://localhost:8761/eureka/apps` với header `Accept: application/json`.
Đăng ký và cache registry cập nhật định kỳ, nên danh sách không đổi ngay lập tức.

Compose bật Eureka cho cả bốn ứng dụng, chờ registry trước khi khởi động Auth và
quảng bá hostname nội bộ `auth`, `trips`, `booking`, `employees`. Cổng registry chỉ
được công bố trên `127.0.0.1`; cấu hình này dành cho máy phát triển.

## Chạy bằng Maven

Terminal thứ nhất, tại gốc repo:

```powershell
mvn -f BE/EurekaServer/pom.xml spring-boot:run
```

Trong **từng terminal** chạy bốn ứng dụng còn lại, khai báo thêm vào các biến DB/JWT sẵn có:

```powershell
$env:EUREKA_ENABLED = 'true'
$env:EUREKA_SERVER_URL = 'http://localhost:8761/eureka/'
$env:EUREKA_INSTANCE_HOSTNAME = 'localhost'
```

Chạy Auth trước để migration/JWKS sẵn sàng, sau đó Booking, Trip và Employee.
Khi chạy riêng hoặc kiểm thử không có registry, bỏ `EUREKA_ENABLED` hoặc đặt `false`.

## Dashboard dùng Eureka như thế nào?

`DashboardSources.sourceUrl()` gọi Spring Cloud LoadBalancer chọn một instance `UP`
của `booking-service` hoặc `trip-service`, rồi gọi API thống kê bằng HTTP. JWT ADMIN
vẫn được chuyển tiếp và mỗi nguồn vẫn kiểm tra issuer/audience/quyền.
Không tìm được instance hoặc nguồn lỗi thì Dashboard trả 503.

Để dùng discovery, bỏ trống `DASHBOARD_ORDERS_STATS_URL` và `DASHBOARD_BUSES_STATS_URL`.
Compose đã làm sẵn. Nếu đặt URL tường minh, Dashboard ưu tiên URL đó để hỗ trợ chạy
riêng và các bộ kiểm thử nguồn HTTP. Việc đăng ký Eureka không tự đổi URL trong frontend.

JWT issuer, Google callback và JWKS giữ URL được cấu hình riêng. Đây là các địa chỉ
xác thực ổn định; registry không phát JWT và không thay AuthService.

## Cấu hình và đọc code

- `EurekaServerApplication`: `@EnableEurekaServer` bật registry.
- `application.yml`: cổng 8761, chế độ một registry và health endpoint.
- POM của bốn client có Eureka starter; Spring tự đăng ký, không cần thêm annotation.
- `spring.application.name` là tên để các service tìm nhau.
- `GET /actuator/health` ở cả năm ứng dụng công khai trạng thái, không công khai chi tiết DB.
- Booking chỉ kiểm tra SMTP khi `BOOKING_MAIL_ENABLED=true`, tránh báo `DOWN` khi chưa bật email.
- Registry dùng heartbeat/health và cache; khi mất kết nối đột ngột, instance có thể
  còn xuất hiện tạm thời. Giữ cơ chế self-preservation mặc định của Eureka.

Các ứng dụng Boot 4.1.1 dùng Cloud 2025.1.2; Auth Boot 4.2.0 dùng Cloud 2026.0.0.
Giữ BOM theo phiên bản Boot, không tắt compatibility verifier để ép chạy.
Tham khảo [ma trận Spring Cloud](https://spring.io/projects/spring-cloud/),
[Cloud 2026.0.0](https://docs.spring.io/spring-cloud-release/reference/index.html) và
[hướng dẫn Eureka](https://docs.spring.io/spring-cloud-netflix/reference/spring-cloud-netflix.html).

## Kiểm thử tích hợp

```powershell
node BE/tests/auth-integration.cjs --eureka
# Hoặc dùng các JAR đã build:
node BE/tests/auth-integration.cjs --eureka --no-build
```

Script tạo PostgreSQL riêng và cổng trống, chạy năm JAR thật, kiểm tra bốn đăng ký
`UP`, health endpoint, đăng nhập/JWT/Google OIDC mô phỏng, quyền chủ đơn và Dashboard
không có URL nguồn cố định. Sau khi đánh dấu Trip `OUT_OF_SERVICE` trong registry,
Dashboard phải trả 503. Script dừng các tiến trình thử khi kết thúc.

Đã kiểm chứng ngày 01/12/2026: năm ứng dụng build thành công, 90 JUnit không lỗi/bỏ qua;
74 kiểm tra HTTP Auth/Eureka và 155 kiểm tra HTTP/đồng thời của bộ nghiệp vụ đều qua.
Employee/Dashboard smoke cũng qua. Dùng JAR thật/PostgreSQL riêng; Compose đã kiểm tra
cấu hình, chưa chạy container cho lần kiểm tra này.
Log tại `.local-integration/2026-12-01T11-30-20-068Z/` và
`.local-integration/2026-12-01T11-30-21-135Z/`; tên thư mục dùng UTC.
