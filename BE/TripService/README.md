# TripService

Một ứng dụng Spring Boot quản lý cả xe (`bus`) và chuyến đi (`trip`), sử dụng PostgreSQL.
Yêu cầu Java 21 trở lên và Maven 3.9 trở lên.

## Cấu trúc

```text
src/main/java/TripService/
├── bus/
│   ├── controller/       # HTTP, validation và mã trạng thái
│   ├── dto/              # Request/response, không trả entity qua API
│   ├── entity/           # Ánh xạ bảng buses
│   ├── mapper/           # Chuyển DTO <-> entity
│   ├── repository/       # Truy vấn database qua Spring Data JPA
│   └── service/
│       └── impl/         # Nghiệp vụ, transaction
├── trip/                 # Các lớp tương tự cho chuyến đi
└── common/
    ├── dto/              # Kết quả phân trang
    └── exception/        # Lỗi nghiệp vụ và xử lý lỗi HTTP tập trung
```

Controller phụ thuộc vào interface `BusService` hoặc `TripService`; implementation nhận
repository qua constructor injection. Mỗi lớp có một trách nhiệm, không dùng lớp CRUD
cha hoặc interface chung chứa những phương thức không liên quan. Mapper chỉ chuyển đổi
dữ liệu; các quyết định như xe có được nhận chuyến và số ghế khi đổi xe nằm ở service.
Các interface service là hợp đồng cho phép thay implementation mà controller không đổi.

## Chạy với PostgreSQL

Khởi động PostgreSQL và tạo database `booking` bằng pgAdmin hoặc `psql`:

```sql
CREATE DATABASE booking;
```

Khởi động Booking Service trước để Flyway tạo bảng đơn và nâng schema lên V5.
Sau đó chạy TripService với cùng database và schema. Khi khởi động, TripService
kiểm tra và bổ sung các bảng `buses`, `trips`, `trip_seat_holds` cùng index tìm kiếm.

Cấu hình tại terminal PowerShell (điền mật khẩu PostgreSQL của bạn):

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5432/booking'
$env:DB_USERNAME = 'postgres'
$env:DB_PASSWORD = '<mat-khau-postgresql>'
$env:TRIP_JWT_ISSUER = '<issuer-cua-dich-vu-xac-thuc>'
$env:TRIP_JWT_JWKS_URI = '<url-bo-khoa-cong-khai-JWKS>'
mvn spring-boot:run
```

Chạy lệnh trong `BE/TripService`. Có thể dùng `./mvnw.cmd` thay `mvn`.
API mặc định tại `http://localhost:8080`. Hibernate dùng `ddl-auto: validate`,
kiểm tra entity khớp schema sau bước khởi tạo SQL. Với bảng đã tồn tại, script dùng
`IF NOT EXISTS`; khi nâng cấp từ bản CRUD, PostgreSQL bổ sung cột `trips.status`.
Chuyến cũ giữ nguyên trạng thái đã lưu; chuyến chưa có trạng thái mặc định là `DRAFT`.
Chuyến mới mặc định là `DRAFT`, hoặc quản trị viên có thể gửi `status: "OPEN"` để mở bán ngay.

## B1 · Tìm chuyến cho khách

Khách gọi hai API sau mà không cần đăng nhập:

- `GET /api/public/trips?from=SGN&to=DLT&date=2027-02-03&times=morning,night&vehicles=limousine&page=0&size=20`
- `GET /api/public/trips/{tripId}`

Hai API chỉ trả chuyến `OPEN`, xe `ACTIVE`, còn ghế và khởi hành **sau** thời điểm hiện tại.
Chuyến không đủ điều kiện trả `404` ở API chi tiết. Ngày và giờ trong bảng `trips` là
giờ địa phương Việt Nam. `date` dùng `yyyy-MM-dd`; `from` và `to` khớp toàn bộ tên hoặc
mã đang lưu, bỏ khoảng trắng hai đầu và không phân biệt hoa thường.

| Bộ lọc | Giá trị |
| --- | --- |
| `times` | `early` [00h, 06h), `morning` [06h, 12h), `afternoon` [12h, 18h), `night` [18h, 24h) |
| `vehicles` | `limousine`, `sleeper` (loại xe chứa “Giường nằm”), `other` (các loại còn lại) |
| `page`, `size` | Trang bắt đầu từ 0, mặc định 20 bản ghi, tối đa 100 |

Các giá trị trong cùng bộ lọc kết hợp bằng OR. Các bộ lọc khác nhau kết hợp bằng AND trước khi phân trang.
Danh sách trả `content`, `page`, `size`, `totalElements`, `totalPages`, sắp theo giờ khởi hành rồi ID.
Ví dụ một phần tử trong `content` (cũng là response của API chi tiết):

```json
{
  "tripId": 12, "tripCode": "VN10", "departure": "SGN", "destination": "DLT",
  "departsAt": "2027-02-03T21:00:00+07:00", "priceVnd": 300000, "availableSeats": 18,
  "bus": { "busId": 1, "type": "Limousine 22 phòng", "seatCount": 22, "seatLayoutVersion": "ABC_ROW_V1" }
}
```

A dùng `tripId` (ID số) để tham chiếu chuyến; `tripCode` là mã hiển thị.
Với `ABC_ROW_V1`, lần lượt xếp A01, B01, C01, A02, B02, C02… đến đủ `seatCount`.
Theo sơ đồ FE, số dãy là `ceil(seatCount / 3)`. Các ghế có số thứ tự dãy đến
`ceil(số dãy / 2)` thuộc tầng 1, phần còn lại thuộc tầng 2. Ví dụ xe 22 chỗ có
A01 ở tầng 1 và A05 ở tầng 2 (định dạng đặt vé của A tương ứng `1A1` và `2A5`).
`availableSeats` lấy từ `trips.empty_seats` tại lúc truy vấn; kết quả tìm kiếm không giữ ghế.

## API quản trị

Mọi endpoint dưới `/api/trips` và `/api/buses` yêu cầu header
`Authorization: Bearer <access-token>`. TripService kiểm tra chữ ký RS256 bằng JWKS,
issuer, thời hạn, subject và audience (mặc định `trip-service`, đổi bằng `TRIP_JWT_AUDIENCE`).
Token thiếu hoặc không hợp lệ trả `401`. Token hợp lệ cần claim `role: ADMIN`; vai trò khác trả `403`.

| Method | URL | Chức năng |
| --- | --- | --- |
| POST | `/api/buses` | Tạo xe |
| GET | `/api/buses?page=0&size=20` | Danh sách xe |
| GET | `/api/buses/{id}` | Chi tiết xe |
| PUT | `/api/buses/{id}` | Thay thế thông tin xe |
| DELETE | `/api/buses/{id}` | Xóa xe chưa có chuyến |
| POST | `/api/trips` | Tạo chuyến |
| POST | `/api/trips/{id}/open` | Mở bán chuyến còn ghế, chưa tới giờ và có xe đang hoạt động |
| GET | `/api/trips` | Danh sách/tìm kiếm chuyến |
| GET | `/api/trips/{id}` | Chi tiết chuyến |
| PUT | `/api/trips/{id}` | Thay thế thông tin chuyến |
| DELETE | `/api/trips/{id}` | Xóa chuyến chưa có ghế được đặt |

`PUT` gửi đầy đủ các trường như khi tạo. Danh sách trả về `content`, `page`, `size`,
`totalElements`, `totalPages`; `page` bắt đầu từ 0, `size` từ 1 đến 100.
Tìm kiếm chuyến hỗ trợ các tham số tùy chọn kết hợp: `departure`, `destination`,
`departureDate` (`yyyy-MM-dd`), `busId`, `page`, `size`.
Điểm đi/đến được so khớp toàn bộ, không phân biệt hoa thường và bỏ khoảng trắng hai đầu.

Tạo xe:

```json
{
  "busCode": "BUS-010",
  "plateNumber": "51B-555.55",
  "type": "Limousine 22 phòng",
  "seatCount": 22,
  "status": "ACTIVE"
}
```

Tạo chuyến (`busId` lấy từ response tạo xe):

```json
{
  "tripCode": "VN10",
  "busId": 1,
  "departure": "SGN",
  "destination": "DLT",
  "departureDate": "2026-12-01",
  "departureTime": "21:00:00",
  "price": 300000.00
}
```

Response chuyến chứa thông tin xe trong trường `bus`. Số ghế trống `emptySeats` do
server khởi tạo từ sức chứa của xe, không nhận từ request CRUD.

## B2 · Vòng đời chuyến

Trong bản này, hai ứng dụng Spring cùng trỏ tới **một database và schema PostgreSQL**.
Booking tạo đơn và TripService sửa chuyến đều khóa cùng dòng `trips` trong giao dịch.
Với database mới, chạy Booking trước để Flyway áp dụng V1–V5, sau đó chạy TripService.
Khi chạy cả hai trên máy cá nhân, đặt `$env:SERVER_PORT = '8081'` trong cửa sổ PowerShell
của Booking và dùng cổng mặc định `8080` cho TripService.
Với database đã chạy Flyway của Booking, nâng Booking lên V5 trước khi khởi động TripService.
Nếu chỉ có schema B1 và chưa có bảng đơn của Booking, thao tác cần đối chiếu lịch sử vé trả `503`.

Quản trị viên gửi `PATCH /api/trips/{id}/status` với JSON như `{"status":"DEPARTED"}`.
API `POST /api/trips/{id}/open` vẫn dùng được. Khi sửa toàn bộ thông tin bằng `PUT`,
trường `status` là tùy chọn. Đổi thông tin và trạng thái trong cùng một request là một giao dịch.

| Trạng thái hiện tại | Có thể chuyển đến |
| --- | --- |
| DRAFT | OPEN, CANCELLED |
| OPEN | DRAFT (đóng bán), DEPARTED, CANCELLED |
| DEPARTED | COMPLETED |
| COMPLETED, CANCELLED | Trạng thái cuối |

Gửi lại trạng thái hiện tại an toàn. Chỉ được xuất bến từ giờ khởi hành Việt Nam.
Từ khi xuất bến hoặc hủy, hành trình và xe được cố định. Khi có vé hiệu lực
(`PENDING`, `PAID`), quản trị viên không thể sửa điểm đi, điểm đến hoặc giờ khởi hành.
Giá mới dùng cho lần đặt vé tiếp theo. Mỗi đơn giữ nguyên `totalPrice` đã tính lúc đặt.

**Ghế đang giữ.** Backend tin cậy dùng JWT ADMIN và gửi
`PUT /api/trips/{id}/holds/{seat}` với `{"ownerToken":"<UUID riêng của phiên chọn ghế>"}`.
Giữ tối đa 5 ghế mỗi phiên trong 5 phút, muộn nhất đến giờ xuất bến.
API tìm chuyến công khai trừ ghế giữ còn hạn khỏi `availableSeats`. Khi ghế cuối được giữ,
chuyến tạm ẩn và tự hiển thị lại nếu khách nhả ghế hoặc hết hạn giữ trước giờ khởi hành.
Gửi `DELETE` cùng đường dẫn và body để nhả ghế. Booking nhận `holdOwnerToken`
trong request tạo đơn và chuyển ghế đang giữ của đúng phiên thành ghế đã đặt trong cùng giao dịch.
Khi còn ghế giữ hoặc đơn chờ thanh toán, thao tác đổi hành trình, đổi xe, đóng bán,
hủy hoặc xóa chuyến trả `409`. Giữ ghế của giao diện Prisma hiện tại vẫn nằm ở DB của FE;
đây là hợp đồng cho lần ghép FE vào Spring ở B6.

**Đổi xe.** Khi chuyến đã có lịch sử vé, xe mới cần cùng sức chứa, cùng phiên bản sơ đồ
và có từng mã ghế lịch sử. Nếu mã ghế đã bị xóa trước V3 và không thể kiểm tra, API từ chối đổi xe.
Khi chuyến đã có lịch sử đơn, kể cả đơn hủy, API từ chối xóa.

**Đóng bán hoặc hủy.** Hủy từng vé ở Booking trước. Hủy đơn `PAID` ghi khoản chờ hoàn
bằng giá gốc của đơn và trả ghế trong cùng giao dịch. Khi đã thực sự hoàn tiền,
quản trị viên ghi nhận chứng từ bằng `PUT /api/trips/{id}/refunds/{orderId}/confirmation`
với `{"reference":"<mã chứng từ>"}`. API ghi người xác nhận và thời điểm, trả `204`;
gửi lại cùng chứng từ không ghi lần hai. Lệnh này chỉ ghi nhận đối soát. Việc chuyển tiền
được thực hiện bên ngoài hai service. Với đơn đã hủy trước V3, nếu thiếu lịch sử thu tiền,
quản trị viên phải đối soát chứng từ trước khi xác nhận. Sau khi mọi vé và khoản chờ hoàn
được xử lý, quản trị viên gửi lại lệnh đóng/hủy chuyến.

## B3 · Phân công xe và tài xế

`TripRequest` và `TripResponse` có `driverId` (ID số nhân viên) và `endsAt` (ISO-8601
có Z/offset, ví dụ `2026-12-02T03:00:00+07:00`). Giờ kết thúc phải sau giờ xuất bến.
DRAFT được phép thiếu phân công; OPEN/DEPARTED bắt buộc có tài xế WORKING với vai trò
Driver/Tài xế và xe ACTIVE. Khi PUT bỏ qua/null driverId hoặc endsAt, giữ phân công cũ.

`GET /api/trips/drivers?startsAt=2026-12-01T21:00:00%2B07:00&endsAt=2026-12-02T03:00:00%2B07:00&excludeTripId=1&departing=false`
trả `driverId`, `msnv`, `name`, `available`, `reason`. Tài xế bận chuyến, nghỉ phép
hoặc đã nghỉ việc vẫn được liệt kê kèm lý do. Khi dùng URLSearchParams, dấu + tự được encode.

Lịch OPEN/DEPARTED kiểm theo khoảng [giờ xuất bến, endsAt); chuyến sau được bắt đầu
đúng endsAt chuyến trước. Khóa xe rồi khóa tài xế trước khi đọc lịch giúp chặn cả
hai request mở bán đồng thời. DRAFT chưa chiếm lịch; vẫn giữ quy tắc CRUD cũ chặn
hai chuyến cùng xe đúng ngày/giờ xuất bến.

Khi chuyển DEPARTED, dù endsAt dự kiến của chuyến trước đã qua, tài xế/xe vẫn không
được xuất bến nếu còn chuyến DEPARTED chưa được quản trị xác nhận COMPLETED.
Giờ kết thúc dự kiến không tự động hoàn thành chuyến.

## B4 · Quản lý xe

`GET /api/buses?status=ACTIVE&type=Limousine&search=51B&page=0&size=20` lọc trạng thái,
loại xe khớp toàn bộ không phân biệt hoa thường, mã/biển số chứa chuỗi search.
`PATCH /api/buses/{id}/status` nhận `{"status":"MAINTENANCE"}` (hoặc ACTIVE/INACTIVE).
Cả PUT hồ sơ và PATCH trạng thái đều từ chối làm xe không ACTIVE khi còn OPEN/DEPARTED.
Chỉ xe chưa có chuyến được đổi số ghế hoặc xóa.

`GET /api/buses/stats` trả số `activeBuses`, `maintenanceBuses`, `inactiveBuses`,
`totalTrips` và tối đa ba `maintenancePlates`. Đây là nguồn HTTP thật cho Dashboard.
Nhân sự, hồ sơ FE và bảo vệ tài xế: [Employee Service](../employee-service/README.md).

## Quy tắc nghiệp vụ

- Mã xe, biển số và mã chuyến không được trùng; database cũng có unique constraint.
- Chỉ xe `ACTIVE` được gán khi tạo/cập nhật chuyến.
- Điểm đi và điểm đến phải khác nhau; giá vé không âm, tối đa 10 chữ số nguyên và 2 số lẻ.
- Một xe không được có hai chuyến cùng ngày và giờ khởi hành. Khi phân công xe,
  service khóa bản ghi xe trong transaction để tuần tự hóa các request cùng xe.
- Xe đã có chuyến không được xóa hoặc thay đổi số ghế.
- Cập nhật giá hoặc đổi sang xe tương thích giữ nguyên số ghế đã đặt.
- Chuyến có ghế đã đặt không được xóa. Các khóa ngoại có sẵn vẫn ngăn xóa dữ liệu
  đang được đơn vé tham chiếu.

Lỗi dùng định dạng `ProblemDetail`: `400` cho dữ liệu không hợp lệ, `404` khi không
tìm thấy, `409` cho xung đột nghiệp vụ/dữ liệu. Lỗi validation request có thêm `errors`
theo tên trường. Thao tác tạo trả `201` kèm `Location`; xóa thành công trả `204`.

Booking sở hữu đơn, giá đã chốt và các ghế đã đặt. Flyway V4 bổ sung tài xế/giờ kết thúc;
V5 bổ sung thời điểm thu tiền. Hướng dẫn Compose chung, JWT nhiều audience và kiểm thử
ba service thật: [Backend README](../README.md). Hợp đồng và các phần Prisma cần chuyển:
[FE handoff](../docs/fe-handoff.md).

## Kiểm thử

Kiểm thử cũng dùng PostgreSQL. Tạo database riêng một lần:

```sql
CREATE DATABASE booking_test;
```

Thiết lập kết nối kiểm thử riêng trong PowerShell rồi chạy tại `BE/TripService`:

```powershell
$env:TEST_DB_URL = 'jdbc:postgresql://localhost:5432/booking_test'
$env:TEST_DB_USERNAME = 'postgres'
$env:TEST_DB_PASSWORD = '<mat-khau-postgresql>'
mvn test
```

Profile `test` dùng schema riêng `tripservice_lifecycle_test` và chạy migration V1, V3, V4 của Booking bằng Flyway.
Maven lấy hai migration từ thư mục `../booking-service`. Các test tự tạo vé cần dùng và bỏ qua dữ liệu demo V2.
Tài khoản kiểm thử cần quyền tạo schema và bảng trong database kiểm thử.
Các test xóa dữ liệu trong schema kiểm thử trước mỗi ca; không dùng cấu hình
`DB_URL`/`DB_USERNAME`/`DB_PASSWORD` của ứng dụng. Một test xác nhận kết nối thực sự
là PostgreSQL và đang ở đúng schema kiểm thử.

Bao gồm CRUD, tìm kiếm/phân trang, validation, dữ liệu trùng, xe không hoạt động,
bảo vệ xe đang có chuyến, giữ nguyên số ghế đã đặt khi cập nhật chuyến và hai request
đồng thời phân công cùng xe tại cùng thời điểm khởi hành.
