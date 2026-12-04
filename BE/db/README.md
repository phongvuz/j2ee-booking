# Database theo service

| Ứng dụng | DB riêng | Dữ liệu |
| --- | --- | --- |
| AuthService | `auth_db` | Tài khoản, Google identity, refresh token và mã đăng nhập |
| TripService | `trip_db` | Xe, lịch chuyến, ID tài xế và khóa phối hợp với Booking |
| Booking Service | `booking_db` | Giữ ghế, đơn/vé, thanh toán, hoàn tiền, email và thông tin hành trình phục vụ đọc vé |
| Employee Service | `employee_db` | Hồ sơ nhân viên và khóa phối hợp phân công tài xế |

Eureka lưu registry trong bộ nhớ. Compose chạy bốn container PostgreSQL, bốn user
và bốn volume. Mỗi ứng dụng dùng một datasource và một thư mục Flyway riêng.
Maven biên dịch mã gọi API và kiểm tra token chung ở `BE/internal-http` vào từng JAR nghiệp vụ.

## Chạy môi trường mới

Từ gốc repo, giữ các cấu hình riêng đã điền trong `BE/.env` và đối chiếu các biến
database mới trong `BE/.env.example`. Mở Docker Desktop và chạy:

```powershell
if (!(Test-Path BE/.env)) { Copy-Item BE/.env.example BE/.env }
docker compose --env-file BE/.env -f BE/compose.yaml up --build -d
docker compose --env-file BE/.env -f BE/compose.yaml ps
```

Nếu chạy lần đầu với DB mới, điền thông tin bootstrap ADMIN và tạo xe, tài xế, chuyến
từ trang quản trị. Các cổng PostgreSQL ở máy là 5433 (Booking), 5434 (Auth), 5435 (Trip),
5436 (Employee). Mỗi volume mới chỉ chứa dữ liệu của một service.

## API và giao dịch giữa service

- Booking hỏi Auth khi tạo đơn của khách có tài khoản. Đơn giữ `user_id` dưới dạng ID.
- Trip quản lý xe, lịch và trạng thái. Booking giữ ghế và lưu đơn trong cùng giao dịch
  PostgreSQL. Việc chuyển giữ ghế thành vé chỉ thành công nếu lưu đơn thành công.
- Trip đọc số ghế từ Booking theo lô khi lọc chuyến công khai, rồi phân trang sau khi
  loại các chuyến hết ghế. Booking lưu thông tin hành trình cần để đọc vé ngay cả lúc
  Trip tạm dừng. Kiểm tra phân công dùng API Employee.
- Các API `/internal/**` yêu cầu header `X-Service-Token`. Tất cả backend dùng cùng
  `INTERNAL_SERVICE_TOKEN`. Cấu hình mẫu chỉ dành cho localhost. Môi trường triển khai
  dùng giá trị ngẫu nhiên riêng và chỉ cho phép các service nội bộ truy cập.
- Trip và Employee có bảng khóa phối hợp. Service ghi xin khóa tại đầu giao dịch và
  trả khóa theo mã riêng sau commit hoặc rollback. Khi có xung đột, API trả 409.
  Khi nguồn không liên lạc được, API phụ thuộc trả 503. Các lỗi nêu trên không mở
  đường cho một lần giữ ghế hoặc phân công thứ hai.

Khóa phối hợp được lưu bền. Nếu tiến trình dừng đột ngột trước khi trả khóa, API
có thể báo 409 cho chuyến/tài xế tương ứng. Log ghi URL nội bộ chứa ID và mã khóa.
Sau khi xác nhận tiến trình giữ khóa đã dừng, giao dịch đã kết thúc và đã kiểm tra
trạng thái vé/chuyến/nhân viên, người quản trị có thể xóa đúng dòng khóa bằng
`DELETE FROM booking_trip_guards WHERE trip_id = ... AND token = ...` trên Trip,
hoặc `DELETE FROM driver_guards WHERE employee_id = ... AND token = ...` trên Employee.
Giữ bảng khóa và các dòng của thao tác đang chạy.

## Chép dữ liệu từ database dùng chung cũ

Cấu hình mới dùng tên volume khác. Volume cũ `booking_data` có thể giữ để sao lưu.
Công cụ `copy-legacy.py` chép các bảng ở schema cũ V12, giữ ID, số thứ tự sinh tự động,
liên kết Google, vé, giao dịch và hàng đợi email. Bảng `bus_employees` cũ không được
nghiệp vụ hiện tại dùng. Các kết nối đi qua công cụ PostgreSQL `psql`.

1. Sao lưu database cũ và dừng các ứng dụng đang ghi dữ liệu. Mở bản sao schema cũ
   V12 trên một cổng khác (ví dụ 5440) để tránh trùng với PostgreSQL Booking mới.
   Nếu container PostgreSQL cũ đang dùng cổng 5433, dừng container đó hoặc đặt
   `BOOKING_DB_PORT` khác trong `BE/.env`.
2. Khởi động bốn DB mới và để Flyway tạo schema rỗng. Dừng bốn ứng dụng trước khi
   chép dữ liệu. Khi khởi động Auth để tạo schema, giữ biến bootstrap trống cho đến
   khi chép xong để DB đích vẫn rỗng. Giữ lại khóa RSA của Auth nếu muốn dùng tiếp JWT.
3. Tạo file cấu hình PostgreSQL service bên ngoài repo, rồi khai báo
   `$env:PGSERVICEFILE` trỏ đến file này. Dùng `PGPASSFILE` hoặc cấu hình mật khẩu của
   PostgreSQL trên máy. Tên các mục và thông số ví dụ:

   | Mục trong file | host | port | dbname | user |
   | --- | --- | --- | --- | --- |
   | `[legacy]` | 127.0.0.1 | 5440 | booking | booking |
   | `[auth_db]` | 127.0.0.1 | 5434 | auth_db | auth_app |
   | `[trip_db]` | 127.0.0.1 | 5435 | trip_db | trip_app |
   | `[employee_db]` | 127.0.0.1 | 5436 | employee_db | employee_app |
   | `[booking_db]` | 127.0.0.1 | 5433 | booking_db | booking_app |

   Mỗi mục là một dòng tiêu đề (ví dụ `[auth_db]`) và các dòng `host=...`,
   `port=...`, `dbname=...`, `user=...`. Nếu `psql` chưa có trong PATH, đặt
   `PG_BIN` tới thư mục `bin` của PostgreSQL.
4. Chạy kiểm tra, rồi chạy lệnh chép:

   ```powershell
   python BE/db/copy-legacy.py
   python BE/db/copy-legacy.py --apply
   ```

   Mỗi database đích commit một lần. Nếu một DB lỗi, DB đó rollback. Các DB đã
   hoàn tất trước đó giữ dữ liệu. Đối chiếu trạng thái từng DB trước lần chạy lại.
   Công cụ kiểm tra DB đích rỗng trước khi chép và chỉ đọc nguồn.
5. Kiểm tra số tài khoản, chuyến và vé, sau đó chạy lại các ứng dụng. Giữ bản sao
   database cũ đến khi đã nghiệm thu đầy đủ.

## Kiểm thử

```powershell
node BE/tests/integration.cjs
node BE/tests/auth-integration.cjs --eureka --no-build
```

Các lệnh trên dùng PostgreSQL tạm. Chúng kiểm schema và quyền kết nối chéo giữa
bốn role, sau đó kiểm nghiệp vụ qua các JAR đang chạy.
