# Hợp đồng ghép Next.js vào Spring

## Phạm vi và nguồn dữ liệu

Lệnh npm ở gốc repo chạy **FE/**. Repo còn bản **FE/frontend/** với trang `/admin`,
Dashboard, nhân viên, thanh toán và tài khoản phong phú hơn. Chọn một bản làm ứng dụng
đích khi chuyển; không sửa một bản rồi coi bản còn lại đã được chuyển.
Hiện các luồng Prisma vẫn chạy MySQL; chưa bật chuyển một phần sang Spring.

Backend B cung cấp Trips/Buses/Employees/Dashboard và làm đầu mối Compose, hợp đồng
và kiểm thử tích hợp. Booking/Orders A sở hữu đơn, ghế đã đặt và tiền đã chốt.
Spring đang dùng chung PostgreSQL cho khóa giao dịch; Prisma không được ghi vào một
bản dữ liệu MySQL riêng trong khi cùng luồng đặt vé đọc Spring.

## Quy ước đã chốt cho adapter BFF

| Dữ liệu | Spring | Quy tắc tại Next.js |
| --- | --- | --- |
| ID chuyến | `tripId` công khai, `id` quản trị, số dương | Giữ ID số; URL parse số dương, không dùng tripCode làm ID |
| tripCode | Mã hiển thị, duy nhất, tối đa 20 ký tự | FE mới đã bỏ trip.code; chỉ thêm mã hiển thị riêng nếu cần |
| busId, driverId, userId | ID số PostgreSQL | FE bus/employee hiện dùng ID chuỗi; phải tra bảng ánh xạ khi nhập dữ liệu, không ép CUID sang số |
| Mã nhân viên | `msnv` ↔ cột `emp_code` | Sinh mã cho hồ sơ mới và giữ mã khi sửa; tên không phải ID |
| Ngày giờ | departsAt có +07:00; CRUD tách departureDate/departureTime | Chuyển form datetime-local bằng múi giờ Việt Nam; endsAt gửi ISO có offset hoặc Z |
| Tiền | JSON number từ BigDecimal, đơn vị VND | Không nhân/chia 100; dùng nguyên giá đơn đã chốt cho đơn cũ |
| Ghế | `ABC_ROW_V1`, capacity `seatCount` | FE `A01/B01/C01/A02…`; Orders dùng `1A1/1B1/1C1/1A2…` |
| Trạng thái vé | `PENDING/PAID/CANCELLED` | Ánh xạ PAID ↔ CONFIRMED, giữ riêng trạng thái thu/hoàn tiền |
| Xe | `ACTIVE/MAINTENANCE/INACTIVE` | Đang hoạt động/Bảo dưỡng/Ngừng hoạt động |
| Nhân viên | `WORKING/ON_LEAVE/RESIGNED` | Đang làm việc/Nghỉ phép/Đã nghỉ việc |
| Phân trang | `page` từ 0, `size` 1–100 | FE page từ 1: gửi page−1; map content sang data, page+1 sang pagination.page |
| Lỗi | HTTP 400/401/403/404/409/503; detail, errors theo trường | BFF giữ mã HTTP, map detail sang message; Orders giữ thêm message/details cho client cũ |

Tuyến trong dữ liệu seed Spring dùng `SGN/DLT/HAN/NHA`, tương ứng Hồ Chí Minh/Đà Lạt/
Hà Nội/Nha Trang. Adapter phải đổi mã lựa chọn của FE sang giá trị tuyến đang lưu;
API Spring so khớp toàn bộ tên/mã và không tự tìm một phần tên thành phố.

Sơ đồ ghế: số dãy `ceil(capacity/3)`, dãy `1..ceil(số dãy/2)` ở tầng 1,
các dãy còn lại tầng 2. Với xe 22 chỗ: A01 → 1A1; A05 → 2A5.
Không ghép sẵn số tầng từ ID ghế cũ nếu chưa kiểm tra capacity/sơ đồ.
Phiên giữ ghế cần UUID bí mật riêng; BFF lấy từ phiên chọn ghế của chính khách,
không chấp nhận tùy ý token của khách khác trong request. Tối đa 5 ghế, hết hạn sau
5 phút hoặc giờ xuất bến. Trạng thái chọn ghế tạm/SSE khác với giữ ghế có hiệu lực.

Nhập dữ liệu cũ phải tạo ánh xạ một-một `legacyId → springId` cho bus/employee/user/order;
lưu lại PNR, tripId, mã ghế và giá đơn. Chuyến đã có vé cần đối chiếu từng ghế gốc.
Không coi hai ID số từ hai database khác nhau là cùng thực thể chỉ vì cùng giá trị.
Không sửa checksum Flyway/migration Prisma đã chạy. Chưa chạy nhập/chuyển dữ liệu cũ trong thay đổi này.

## Đối chiếu route và trang server

| Next.js | Nguồn Spring / công việc tại adapter |
| --- | --- |
| `GET /api/trips` công khai | `/api/public/trips`; map from/to/date/times/vehicles và page/size, trả data/pagination |
| `GET /api/trips?admin=true`, POST/PUT/DELETE trips | `/api/trips`; tách hẳn endpoint công khai và quản trị; sinh tripCode; map trường CRUD |
| `/api/admin/dispatch` | `/api/trips/drivers?startsAt=&endsAt=&excludeTripId=&departing=`; giữ reason khi bận |
| `/api/buses`, `/api/buses/[id]/status` | `/api/buses`, `PATCH /api/buses/{id}/status`; map plate↔plateNumber, capacity↔seatCount |
| `/api/employees`, chi tiết/trạng thái | `/employees/search`, `/employees/{id}`, PATCH status; map hồ sơ và enum |
| `/api/admin/stats` | `/dashboard/stats`; map số liệu ngày/tháng sang revenueToday/revenueThisMonth, tự tính growth từ các kỳ so sánh |
| `/api/bookings`, `/api/admin/orders` | Khách dùng `/api/v1/customer/orders` với JWT CLIENT; quản trị dùng `/api/v1/orders` với ADMIN. Một đơn Spring chứa nhiều ghế, FE hiện có các dòng vé gom PNR |
| `/api/admin/orders/[id]/payment` | A: pay và chứng từ hoàn; FE hiện có sổ giao dịch chi tiết, cần hợp đồng ledger trước khi đổi màn thanh toán |
| `/api/trips/[id]/holds`, `/api/seats/hold` | `/api/trips/{id}/holds/{seat}`; chuyển mã ghế và quản lý ownerToken ở BFF |
| `/api/trips/[id]/availability` | Booked seats của A cộng holds; chưa có snapshot holds công khai của Spring, cần BFF/API snapshot trước khi chuyển realtime |
| `/api/trips/[id]/seat-events`, `/stream` | FE hiện giữ lựa chọn/SSE trong tiến trình và DB; chuyển nguồn sự kiện/snapshot cùng với holds/orders, không chỉ đổi GET tìm chuyến |
| `/api/trips/locations` | FE/frontend lấy Prisma; cần danh mục tuyến hoặc cấu hình tuyến dùng chung trước khi bỏ Prisma |
| `/api/auth/*`, `/api/customer/profile` | AuthService đã có register/login/refresh/logout/me, Google start/link/exchange. BFF quản lý cookie HttpOnly và callback PKCE; giữ userId từ JWT, không lấy ID phiên Prisma làm ID Spring |
| `/api/users/*` | `/api/admin/users` đã có danh sách ADMIN. Các thao tác sửa vai trò/trạng thái trên FE cần hợp đồng quản trị tài khoản riêng trước khi chuyển |

Bản `FE/frontend` còn lọc `maxPrice/minSeats` và tùy chọn sort ở các bảng. Spring
hiện cung cấp các bộ lọc B1–B4 và thứ tự cố định, chưa nhận các tham số mở rộng đó.
Khi chuyển màn hình cần thêm bộ lọc/sort ở server hoặc điều chỉnh hợp đồng FE;
không lọc riêng một trang rồi coi `totalElements` là tổng đã lọc. Thống kê toàn bộ
chuyến/trạng thái trong bảng quản trị cũng cần API tổng hợp riêng, không cộng dữ liệu
của một trang để giả thành thống kê toàn hệ thống.

Các truy vấn Prisma trực tiếp cần thay cả ở server page:

- Cả hai bản: `app/(client)/trips/[id]/page.tsx` và `app/lab/nextjs/[id]/page.tsx`.
- Bản `FE/frontend`: thêm `app/(client)/bookings/page.tsx`, `profile/page.tsx`,
  `success/page.tsx`, `app/admin/payments/page.tsx`.
- `FE/services/{trip,bus,order,booking,seat}Service.ts` vẫn dùng Prisma.
- `FE/frontend/services/` còn `employeeService`, `dashboardService`, `userService`,
  `paymentService`, `bookingFinanceService`, `bookingExpiryService` dùng Prisma.
- Route auth/login, auth/register, customer/profile, dispatch, locations, holds,
  seat-events/stream cũng có truy vấn trực tiếp; không chỉ thay service mà bỏ qua route.

## Thứ tự chuyển và kiểm tra

1. Chọn FE đích và hoàn thành ánh xạ ID trên database thử. AuthService thật đã thay
   local-auth; cấu hình Google và cách ghép BFF tại [AuthService README](../AuthService/README.md).
2. Viết adapter server có timeout, giữ HTTP status và không cache trạng thái ghế.
   JWT chỉ ở server; không dùng `NEXT_PUBLIC_*` để lưu token. Khách gọi nhóm
   `/api/v1/customer/orders` bằng JWT CLIENT; không mượn JWT ADMIN để bỏ qua quyền chủ đơn.
3. Thay tìm chuyến, trang server chi tiết, giữ ghế, đặt/hủy vé và realtime trong cùng
   luồng dữ liệu. Trước khi bật cần bổ sung snapshot holds/sự kiện, route locations,
   ledger thanh toán và các thao tác quản trị tài khoản còn thiếu theo bảng trên.
4. Map `RecentOrder` của Dashboard sang hàng giao diện; không cast thẳng sang
   `OrderItem` vì FE có transactions, user, trip còn Spring trả dữ liệu tóm tắt.
   `ticketsSold` đếm ghế, FE hiện đếm RECEIPT ở Dashboard; thống nhất dùng số ghế bán.
5. Chạy lại bộ `BE/tests/integration.cjs`, test FE và hai phiên khách cùng chọn một ghế.
   Xác nhận 401/403, 409, 503 đều hiển thị được và server page không đọc MySQL cũ.

Đây là các phụ thuộc được phát hiện khi đối chiếu, không phải tuyên bố FE đã chuyển
xong. Không bật cơ chế chuyển nửa luồng trong repo hiện tại.
