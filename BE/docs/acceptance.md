# Nghiệm thu B1–B6

Cập nhật 01/12/2026: đã triển khai AuthService mật khẩu/Google và phân quyền khách
theo chủ đơn. Kết quả **76 JUnit + 180 HTTP/đồng thời** tại
[nghiệm thu AuthService](auth-acceptance.md); phần kết quả 30/11 bên dưới giữ lịch sử.

| Bước | Phần triển khai | Minh chứng kiểm thử |
| --- | --- | --- |
| B1 | DTO công khai riêng; OPEN/còn ghế/chưa khởi hành; lọc tuyến/ngày Việt Nam/khung giờ/loại xe; JWT ADMIN ở quản trị | PublicTripSearchTests, TripServiceApiTests, integration.cjs |
| B2 | 5 trạng thái; bảo vệ vé/holds/lịch sử; đổi xe tương thích; chốt giá; khoản chờ hoàn và chứng từ | Nhóm Lifecycle của TripServiceApiTests và HTTP Booking↔Trips thật |
| B3 | driverId, endsAt; lý do bận; chồng lịch [start,end); chặn xuất bến khi chuyến trước chưa COMPLETED | HTTP overlap, khoảng tiếp giáp, mở đồng thời cùng xe/tài xế và xuất bến |
| B4 | Tìm kiếm/phân trang/thống kê/trạng thái xe và nhân sự; hồ sơ FE; khóa chống mất điều kiện khi đang phân công | Race mở bán với nghỉ phép/đổi vai trò/bảo dưỡng và kiểm tra dữ liệu sau commit |
| B5 | Orders stats thật, Buses stats thật, Dashboard HTTP, cận UTC, ngày/tháng, đơn mới và cảnh báo | Kỳ rỗng, đúng 00h/24h Việt Nam, tiền thu/hoàn, số ghế, nguồn mất/lỗi/timeout/redirect |
| B6 | Compose chung/cổng/URL/JWT, bộ tích hợp PostgreSQL và ba JAR, hợp đồng ID/ghế/status/phân trang/lỗi và kiểm kê Prisma | integration.cjs; compose config; fe-handoff.md |

FE vẫn dùng Prisma. Phần chuyển toàn bộ FE phụ thuộc snapshot realtime, sổ giao dịch
thanh toán và Auth/User của A như đã đối chiếu trong [fe-handoff.md](fe-handoff.md).
Không đánh dấu việc chuyển FE hoàn tất khi chưa thay các nguồn này.

## Kết quả xác minh ngày 30/11/2026

- TripService: **43 test JUnit**, không lỗi/không bỏ qua.
- Booking: **30 test JUnit**, không lỗi/không bỏ qua.
- Ba JAR với PostgreSQL 18.3 riêng: **121 kiểm tra HTTP/đồng thời** đã qua.
- Employee API smoke và Dashboard API smoke: **đã qua**, gồm lỗi nguồn, timeout,
  redirect, dữ liệu sai và từ chối truy cập theo vai trò.
- CORS preflight của Booking và từ chối ghi bằng JWT CLIENT: **đã qua**.
- `docker compose --env-file BE/.env.example -f BE/compose.yaml config --quiet`: **đã qua**.
- `git diff --check`: **đã qua**.
- Script đã dừng toàn bộ JVM thử và PostgreSQL thử khi kết thúc thành công.

Lệnh: `node BE/tests/integration.cjs`, chạy tại gốc repo. Log lần xác minh cuối:
`.local-integration/2026-11-30T13-44-05-364Z/`. Host dùng Java 24, biên dịch release 21.
Docker Engine không truy cập được trong môi trường này, nên chưa chạy các container
Compose; việc tích hợp được xác minh bằng PostgreSQL và ba JAR thật trên máy.

### B1 · Tìm chuyến và phân quyền

Đã kiểm tra lọc trước phân trang, các cận khung giờ/ngày Việt Nam, DTO công khai,
chuyến ẩn khi hết ghế/đang giữ ghế, chữ ký/issuer/audience/hạn JWT và quyền ADMIN.

### B2 · Vòng đời chuyến

Đã kiểm tra các bước chuyển trạng thái, chặn sửa lịch khi còn vé, bảo vệ holds/lịch sử,
đổi xe tương thích, giữ giá đơn cũ và áp giá mới cho đơn sau, chứng từ hoàn idempotent.

### B3 · Xe và tài xế

Đã kiểm tra chồng lịch từng tài nguyên, hai khoảng tiếp giáp, hai lần mở đồng thời,
danh sách tài xế bận và chặn xuất bến khi chuyến trước chưa hoàn thành thực tế.

### B4 · Quản lý xe và nhân sự

Đã kiểm tra hồ sơ, lọc/phân trang/thống kê, nghỉ mềm, chặn mất điều kiện khi còn lịch;
chạy lặp các cuộc đua mở bán với nghỉ phép, đổi vai trò và bảo dưỡng, rồi đọc lại DB
để xác nhận không có OPEN với xe/tài xế không hợp lệ.

### B5 · Dashboard nguồn thật

Đã kiểm tra số tiền thu/hoàn, khoản chờ hoàn, đếm nhiều ghế trong một đơn,
đúng hai cận 00h/24h Việt Nam, chuỗi ngày/tháng có điểm 0, đơn mới và cảnh báo,
nguồn bị dừng trả 503. Không dùng dữ liệu giả để thay nguồn trong lượt tích hợp chính.

### B6 · Tích hợp và bàn giao

Đã xác minh ba service gọi nhau bằng JWT qua HTTP, cấu hình Compose hợp lệ và đã
đối chiếu hai bản FE, route/server page, ID, tripCode, mã ghế, trạng thái, phân trang
và lỗi. Việc chạy container và chuyển hoàn toàn FE vẫn được phân biệt rõ với kết quả
backend đã kiểm thử; các phụ thuộc còn lại nằm trong tài liệu bàn giao.
