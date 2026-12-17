# Employee Service và Dashboard

Chạy chung, cấu hình JWT/database và kiểm thử: [BE/README.md](../README.md).
API nhân sự và Dashboard đều yêu cầu JWT ADMIN audience `employee-service`.

Hồ sơ/danh sách nhân viên và Dashboard dùng envelope `{"data": ...}` theo DTO hiện tại;
search/stats nhân viên giữ cấu trúc phân trang/tổng hợp riêng. Xác thực dùng
[AuthService thật](../AuthService/README.md); CLIENT không được gọi API quản trị này.

## Nhân viên

| Method | URL | Nội dung |
| --- | --- | --- |
| GET | `/employees/search?status=WORKING&role=Driver&department=Điều hành&search=An&page=0&size=20` | Lọc trước khi phân trang |
| GET | `/employees` | Danh sách không phân trang, giữ tương thích client cũ |
| GET | `/employees/{id}` | Hồ sơ |
| GET | `/employees/stats` | `current`, `working`, `onLeave`, `resigned`, `total`, `drivers` |
| GET | `/employees/{id}/driver-eligibility` | `eligible` |
| POST | `/employees` | Tạo hồ sơ, trạng thái WORKING, trả 201 |
| PUT | `/employees/{id}` | Sửa hồ sơ |
| PATCH | `/employees/{id}/status` | `{"status":"ON_LEAVE"}` hoặc `WORKING` |
| DELETE | `/employees/{id}` | Nghỉ việc mềm, trả 204 |

Hồ sơ nhận `msnv`, `name`, `role`, `phone`, `email`, `department`, `avatar`,
`identityCard`, `address`, `startDate` (yyyy-MM-dd). Bốn trường đầu bắt buộc;
các trường bổ sung có thể bỏ qua để giữ dữ liệu cũ khi sửa. `createdAt` do server tạo.
Mã, điện thoại và email không được trùng; email so khớp không phân biệt hoa thường.

Tài xế hợp lệ có vai trò `Driver` hoặc `Tài xế` và trạng thái `WORKING`.
Không cho nghỉ phép/nghỉ việc hoặc đổi sang vai trò khác khi còn chuyến OPEN/DEPARTED.
Nhân viên RESIGNED không thể chuyển lại WORKING bằng API trạng thái.
`drivers` đếm tài xế chưa nghỉ việc, gồm cả người đang nghỉ phép; `current` không gồm
người đã nghỉ việc; `total` gồm toàn bộ hồ sơ. Tìm kiếm phân trang bắt đầu từ 0,
size 1–100, trả `content/page/size/totalElements/totalPages`.

## Dashboard

`GET /dashboard/stats?from=2026-11-01&to=2026-11-30`.
`from`, `to` bao gồm cả ngày đầu/cuối theo Việt Nam, tối đa 366 ngày.
Bỏ cả hai để xem hôm nay; thiếu một cận hoặc thứ tự sai trả 400.

Ngày 30/11/2026 được gửi sang Orders dưới dạng
`fromInclusive=2026-11-29T17:00:00Z`, `toExclusive=2026-11-30T17:00:00Z`.
Không lấy ngày theo múi giờ mặc định của máy hoặc trừ cố định giờ trong Java.

Response giữ `from`, `to`, `revenueVnd`, `ticketsSold`, `activeBuses`, `employees`,
và bổ sung `buses`, `receivedVnd`, `refundedVnd`, `refundDue`, `amountDue`, `totalUsers`,
`daily`, `monthly`, `recentOrders`, `systemAlerts`.
Các kỳ không có giao dịch có số tiền/vé bằng 0 và vẫn có các điểm ngày/tháng bằng 0.
Số xe/nhân sự, khoản chờ thu/hoàn và tổng tài khoản là ảnh chụp hiện tại toàn hệ thống.

Nguồn Orders: `/api/v1/orders/stats`; nguồn xe: `/api/buses/stats`. Dashboard gọi HTTP,
không đọc thẳng bảng Orders/Buses. Nguồn không kết nối được, timeout, từ chối JWT,
redirect hoặc trả dữ liệu sai đều thành 503. Không trả số 0 thay cho lỗi nguồn.
Kết nối giới hạn 2 giây, đọc 3 giây và không đi theo redirect.

Trong Compose, Dashboard dùng [Eureka](../EurekaServer/README.md) để tìm instance
`booking-service` và `trip-service` thay cho URL cố định. Nếu chạy riêng, có thể
đặt `DASHBOARD_ORDERS_STATS_URL`/`DASHBOARD_BUSES_STATS_URL`; URL tường minh được ưu tiên.

`systemAlerts` báo số xe MAINTENANCE, số nhân viên ON_LEAVE và tối đa ba biển số/tên
minh họa. `daily` có `period` yyyy-MM-dd; `monthly` có yyyy-MM. Mỗi điểm gồm
`receivedVnd`, `refundedVnd`, `revenueVnd`, `ticketsSold`.
