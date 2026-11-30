# Lịch sử xây dựng Employee Service

Sau mỗi bước đã hoàn thành, thêm mục mới gồm mục tiêu, file đã tạo hoặc sửa, lý do thay đổi, hệ quả nếu thiếu và kết quả kiểm tra.

## Bước 1 — Khởi tạo dự án Spring Boot

Mục tiêu là tạo một service backend có thể biên dịch và khởi động độc lập bằng Maven.

| Thao tác | File | Lý do và hệ quả nếu thiếu |
| --- | --- | --- |
| Tạo | [pom.xml](pom.xml) | Khai báo Java 21, Spring Boot 4.1.1, Spring Web MVC và plugin Spring Boot. Maven cần POM để nhận diện dự án, tải thư viện và chạy lệnh build. Nếu thiếu POM, Maven báo lỗi khi chạy `mvn spring-boot:run` trong thư mục service. |
| Tạo | [EmployeeServiceApplication.java](src/main/java/com/booking/employee/EmployeeServiceApplication.java) | Chứa hàm `main` và `@SpringBootApplication` để chạy ứng dụng. Nếu thiếu lớp này, `mvn spring-boot:run` không tìm được lớp chính. |

**Kiểm tra.** Service khởi động thành công. `GET /` trả `404` vì chưa có route. Chưa xác minh đóng gói JAR vì môi trường thiếu thư viện trong bộ nhớ đệm và không truy cập được Maven Central.

## Bước 2 — Ánh xạ Employee và kết nối PostgreSQL

Mục tiêu là dùng Spring Data JPA với bảng `employees` đã định nghĩa trong [script-db.txt](../../script-db.txt).

| Thao tác | File | Lý do và hệ quả nếu thiếu |
| --- | --- | --- |
| Sửa | [pom.xml](pom.xml) | Thêm Spring Data JPA cho Hibernate và repository, thêm driver JDBC để kết nối PostgreSQL. Thiếu JPA thì các lớp dùng `jakarta.persistence` và `JpaRepository` không biên dịch được. Thiếu driver thì ứng dụng không mở được kết nối PostgreSQL. |
| Tạo | [Employee.java](src/main/java/com/booking/employee/model/Employee.java) | Ánh xạ hồ sơ Java vào bảng `employees`, gồm ID do PostgreSQL sinh và các cột `emp_code`, `name`, `role`, `phone`, `status`. Nếu thiếu lớp này, `EmployeeRepository` không biên dịch được. |
| Tạo | [EmployeeStatus.java](src/main/java/com/booking/employee/model/EmployeeStatus.java) | Giới hạn trạng thái Java theo ba giá trị trong SQL là `WORKING`, `ON_LEAVE` và `RESIGNED`. Nhân viên mới mặc định `WORKING` trong `Employee.java`. Nếu thiếu enum, `Employee.java` không biên dịch được. |
| Tạo | [EmployeeRepository.java](src/main/java/com/booking/employee/repository/EmployeeRepository.java) | Cho Spring Data JPA cung cấp `findAll()`, `findById()` và `save()`. Ứng dụng hiện vẫn khởi động được nếu bỏ file này. Tầng nghiệp vụ sẽ không biên dịch khi tham chiếu đến repository đã bị bỏ. |
| Tạo | [application.yml](src/main/resources/application.yml) | Bật `ddl-auto: validate` để phát hiện thiếu bảng hoặc sai kiểu cột lúc khởi động, đồng thời tắt `open-in-view` để tầng web không giữ phiên truy cập dữ liệu. Nếu thiếu file, lỗi cấu trúc bảng có thể chỉ lộ ra khi truy vấn. |
| Chuyển vị trí | [EmployeeServiceApplication.java](src/main/java/com/booking/employee/EmployeeServiceApplication.java) | Đưa lớp khởi động từ `src/main/resources/java` về `src/main/java`. Maven biên dịch Java từ `src/main/java`. Nếu để ở `resources`, bản build sạch chỉ sao chép file nguồn và không sinh lớp khởi động. |

**Cấu hình kết nối.** Spring Boot đọc `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` và `SPRING_DATASOURCE_PASSWORD` từ môi trường.

**Kiểm tra.** Đã khởi động service với PostgreSQL 18.3 tạm, nạp schema từ `script-db.txt` và xác minh Hibernate kiểm tra bảng thành công. Lần chạy thử dùng driver JDBC `42.7.11` có sẵn trong máy. POM dùng phiên bản do Spring Boot quản lý.

## Bước 3 — Triển khai API quản lý nhân viên

| API | Kết quả |
| --- | --- |
| `GET /employees` | `200` và danh sách nhân viên, gồm cả hồ sơ đã nghỉ việc. |
| `POST /employees` | `201` và hồ sơ mới có trạng thái `WORKING`. |
| `PUT /employees/{id}` | `200` và hồ sơ đã cập nhật. Trạng thái làm việc được giữ nguyên. |
| `DELETE /employees/{id}` | `204` sau khi chuyển hồ sơ sang `RESIGNED`. Gọi lại vẫn trả `204`. |

`POST` và `PUT` nhận JSON gồm `msnv`, `name`, `role` và `phone`. API trả `400` khi dữ liệu không hợp lệ, `404` khi ID không tồn tại và `409` khi trùng mã nhân viên hoặc số điện thoại.

| Thao tác | File | Lý do và hệ quả nếu thiếu |
| --- | --- | --- |
| Tạo | [EmployeeController.java](src/main/java/com/booking/employee/controller/EmployeeController.java) | Gắn các phương thức HTTP vào `/employees`. Nếu bỏ controller, các route này trả `404`. |
| Tạo | [EmployeeRequest.java](src/main/java/com/booking/employee/dto/EmployeeRequest.java) | Định nghĩa bốn trường đầu vào và kiểm tra nội dung, độ dài theo schema trước khi lưu. Nếu bỏ file, controller và service không biên dịch. Nếu bỏ phần kiểm tra, dữ liệu sai có thể lọt đến cơ sở dữ liệu hoặc được lưu, tùy ràng buộc của cột. |
| Tạo | [EmployeeService.java](src/main/java/com/booking/employee/service/EmployeeService.java) | Điều phối truy vấn, lưu, sửa và chuyển trạng thái. Giao dịch giữ khóa đến khi sửa hoặc cho nghỉ việc xong. Lỗi trùng khóa từ PostgreSQL được chuyển thành `409`. Nếu thiếu service, controller không biên dịch. |
| Sửa | [Employee.java](src/main/java/com/booking/employee/model/Employee.java) | Thêm `updateProfile()` và `resign()` để chỉnh hồ sơ và trạng thái theo hai thao tác riêng. Nếu thiếu các phương thức này, service không biên dịch. |
| Sửa | [EmployeeRepository.java](src/main/java/com/booking/employee/repository/EmployeeRepository.java) | Thêm truy vấn khóa bản ghi khi sửa hoặc cho nghỉ việc. Nếu bỏ riêng khóa, hai yêu cầu đồng thời có thể ghi đè trạng thái `RESIGNED` bằng trạng thái cũ. |
| Sửa | [application.yml](src/main/resources/application.yml) | Mặc định chỉ lắng nghe ở `127.0.0.1` trong giai đoạn triển khai API và bật phản hồi lỗi JSON chuẩn. Nếu bỏ hai thiết lập mới, service có thể lắng nghe trên mọi giao diện mạng và lỗi có thể mất thông tin chi tiết chuẩn. |
| Tạo | [employee-api-smoke.ps1](tests/employee-api-smoke.ps1) | Kiểm tra bốn API qua HTTP với PostgreSQL tạm. Nếu thiếu file, cần kiểm tra lại các trường hợp này thủ công. |
| Sửa | [LICH-SU.md](LICH-SU.md) | Ghi kết quả và lý do thay đổi của bước 3 để thành viên khác theo dõi. |

**Kiểm tra.** Script đã chạy đạt trên PostgreSQL 18.3 tạm với JDBC `42.7.11`. Các ca gồm dữ liệu rỗng hoặc quá dài, mã và số điện thoại trùng, ID không tồn tại, sửa hồ sơ, cho nghỉ việc hai lần và kiểm tra hồ sơ vẫn còn trong danh sách. Chạy lại bằng PowerShell 7 từ thư mục `BE/employee-service` khi service đang kết nối cơ sở dữ liệu tạm.

```powershell
pwsh -File tests/employee-api-smoke.ps1 -BaseUrl http://127.0.0.1:8080
```

**Phạm vi ở bước 3.** API chạy thử cục bộ. Quy tắc xử lý tài xế còn chuyến sắp chạy cần thống nhất với Trip Service trước khi tích hợp.

### Điều chỉnh bước 3 — Dùng `msnv`

Đổi trường `empCode` thành `msnv` trong JSON gửi lên và trả về. Ví dụ `"msnv": "NV001"`. Mã vẫn bắt buộc, tối đa 20 ký tự, duy nhất và lưu vào cột `emp_code` để tương thích với dữ liệu hiện có.

| Thao tác | File | Lý do và hệ quả nếu bỏ thay đổi |
| --- | --- | --- |
| Sửa | [EmployeeRequest.java](src/main/java/com/booking/employee/dto/EmployeeRequest.java) | Đọc `msnv` từ JSON và dùng tên này trong lỗi `400`. Tên cũ khiến service không tìm được accessor `msnv()`. |
| Sửa | [Employee.java](src/main/java/com/booking/employee/model/Employee.java) | Dùng `getMsnv()` để trả `msnv` qua API, đồng thời ánh xạ vào cột `emp_code`. Getter cũ khiến phản hồi trả tên trường cũ. |
| Sửa | [EmployeeService.java](src/main/java/com/booking/employee/service/EmployeeService.java) | Lấy mã qua `request.msnv()` khi tạo hoặc sửa hồ sơ. Lời gọi accessor cũ gây lỗi biên dịch. |
| Sửa | [employee-api-smoke.ps1](tests/employee-api-smoke.ps1) | Gửi và kiểm tra `msnv` khi tạo, sửa và liệt kê. Payload cũ thiếu `msnv` và nhận `400`. |
| Sửa | [LICH-SU.md](LICH-SU.md) | Cập nhật tên trường trong hướng dẫn API và ghi lại thay đổi. |

**Kiểm tra.** Script đã chạy đạt trên PostgreSQL tạm, gồm tạo và đổi `msnv`, đọc lại mã sau khi lưu, từ chối mã trùng và báo đúng trường khi thiếu `msnv`.

## Bước 4 — Áp dụng quyền ADMIN trên API Employee Service

Theo [file phân tích](../../phan-tich-du-an-dat-ve-xe.md), thành viên 4 phụ trách đăng nhập và cấp JWT. Thành viên 3 kiểm tra JWT và áp dụng quyền trên bốn API nhân viên của mình.

| Yêu cầu đến `/employees` | Kết quả |
| --- | --- |
| Thiếu Bearer token hoặc JWT không hợp lệ | `401 Unauthorized`. |
| JWT hợp lệ của `CLIENT` hoặc `STAFF` | `403 Forbidden`. |
| JWT hợp lệ với `role` là `ADMIN` | Chuyển đến controller xử lý nghiệp vụ. |

| Thao tác | File | Lý do và hệ quả nếu thiếu |
| --- | --- | --- |
| Tạo | [SecurityConfig.java](src/main/java/com/booking/employee/config/SecurityConfig.java) | Dùng Spring Security kiểm tra chữ ký JWT, bên cấp, đối tượng nhận và thời hạn. Chỉ ánh xạ `role: ADMIN` thành quyền quản lý nhân viên. Nếu thiếu file, service mất quy tắc Bearer JWT và phân quyền `ADMIN` dành riêng cho các API này. |
| Sửa | [pom.xml](pom.xml) | Thêm starter OAuth2 Resource Server để Spring nhận và xác thực Bearer JWT. Nếu thiếu dependency, `SecurityConfig.java` không biên dịch được. |
| Sửa | [application.yml](src/main/resources/application.yml) | Đọc thông tin bên cấp JWT, URL bộ khóa công khai và đối tượng nhận từ môi trường. Nếu thiếu biến bên cấp hoặc URL bộ khóa, service không khởi động vì thiếu cấu hình xác thực. |
| Sửa | [employee-api-smoke.ps1](tests/employee-api-smoke.ps1) | Kiểm tra `401` và `403` trên cả bốn API trước khi chạy các ca nghiệp vụ bằng token `ADMIN`. Nếu dùng script trước bước 4, các yêu cầu nghiệp vụ thiếu token sẽ nhận `401`. |
| Sửa | [LICH-SU.md](LICH-SU.md) | Ghi phạm vi thành viên 3, cấu hình cần khi tích hợp và kết quả kiểm thử. |

**Hợp đồng JWT đề xuất để tích hợp.** JWT ký bằng `RS256`, có `iss`, `sub`, `aud`, `exp` và `role`. Đặt `EMPLOYEE_JWT_ISSUER` theo giá trị `iss`, `EMPLOYEE_JWT_JWKS_URI` theo URL bộ khóa công khai của Auth Service và `EMPLOYEE_JWT_AUDIENCE` theo `aud` đã thống nhất. Giá trị mặc định của audience là `employee-service`. Đây là cấu hình phía Employee Service cần đối chiếu với thành viên 4 khi Auth Service sẵn sàng.

**Kiểm tra.** `mvn package` thành công. Đã chạy JAR với PostgreSQL 18.3 và bộ khóa JWT tạm. Kiểm thử đạt cho `ADMIN`, `STAFF`, `CLIENT`, yêu cầu thiếu token, chữ ký sai, token hết hạn, sai `iss` hoặc `aud`, và thiếu `sub` hoặc `exp`. Để chạy lại script từ `BE/employee-service` trên cơ sở dữ liệu tạm, đặt `EMPLOYEE_TEST_ADMIN_TOKEN`, `EMPLOYEE_TEST_STAFF_TOKEN` và `EMPLOYEE_TEST_CLIENT_TOKEN` bằng ba JWT thử tương ứng.

```powershell
pwsh -File tests/employee-api-smoke.ps1 -BaseUrl http://127.0.0.1:8080
```

### Bổ sung bước 4 — Token thử cho Postman

| Thao tác | File | Lý do và hệ quả nếu thiếu |
| --- | --- | --- |
| Tạo | [postman-jwt-fixture.cjs](tests/postman-jwt-fixture.cjs) | Tạo khóa tạm, in JWT thử cho ba quyền và phục vụ khóa công khai tại `127.0.0.1:8091`. Dùng để kiểm tra CRUD và phân quyền khi Auth Service chưa sẵn sàng. Thiếu file thì cần JWT và JWKS từ Auth Service hoặc bộ dữ liệu thử khác. |
| Sửa | [LICH-SU.md](LICH-SU.md) | Ghi cách dùng token thử và kết quả kiểm tra. |

Chạy `node tests/postman-jwt-fixture.cjs` từ `BE/employee-service` và giữ tiến trình mở. Đặt `EMPLOYEE_JWT_ISSUER=http://127.0.0.1:8091`, `EMPLOYEE_JWT_JWKS_URI=http://127.0.0.1:8091/jwks.json` và `EMPLOYEE_JWT_AUDIENCE=employee-service` cho Employee Service. Dán JWT thử vào mục **Authorization → Bearer Token** trong Postman. Token hết hạn sau 30 phút.

**Kiểm tra.** Bộ token thử đã chạy đạt toàn bộ `employee-api-smoke.ps1` trên JAR và PostgreSQL tạm.

## Quyết định kiến trúc Dashboard

Dashboard là module chạy trong cùng ứng dụng Spring Boot với Employee Service. Module có package riêng `com.booking.employee.dashboard` để giữ logic tổng hợp tập trung và dùng chung lần triển khai. Số liệu nhân sự lấy từ lớp nghiệp vụ Employees. Doanh thu, vé bán và xe hoạt động lấy qua API của service phụ trách.

| Thao tác | File | Lý do |
| --- | --- | --- |
| Sửa | [phan-tich-du-an-dat-ve-xe.md](../../phan-tich-du-an-dat-ve-xe.md) | Đồng bộ phân công, nguồn số liệu và vị trí module theo quyết định chạy chung ứng dụng. |
| Sửa | [LICH-SU.md](LICH-SU.md) | Ghi quyết định kiến trúc để dùng khi triển khai API `GET /dashboard/stats`. |

## Dashboard bước 1 — API tổng hợp và hợp đồng tích hợp

`GET /dashboard/stats` dùng JWT của `ADMIN`. Có thể gửi `?from=2026-11-26&to=2026-11-27` để thống kê doanh thu và vé bán qua hai ngày, tính cả ngày đầu và ngày cuối theo giờ Việt Nam. Bỏ cả hai để dùng ngày hiện tại. API trả `400` nếu chỉ có một ngày, sai định dạng hoặc đảo thứ tự. Xe và nhân sự được đếm tại lúc yêu cầu.

```json
{
  "from": "2026-11-26",
  "to": "2026-11-27",
  "revenueVnd": 600000,
  "ticketsSold": 2,
  "activeBuses": 3,
  "employees": { "current": 5, "working": 4, "onLeave": 1, "resigned": 0 }
}
```

| Bên cung cấp | Hợp đồng đề xuất để tích hợp |
| --- | --- |
| **TV1 — Orders** | Đặt `DASHBOARD_ORDERS_STATS_URL` là URL endpoint, ví dụ `https://orders.example/orders/stats`. Dashboard gửi `GET` với hai timestamp UTC `fromInclusive` và `toExclusive`. Trả JSON `{ "revenueVnd": 600000, "ticketsSold": 2 }`. Doanh thu là tiền thực thu trừ tiền đã hoàn trong kỳ, tính theo thời điểm giao dịch. Vé bán đếm số ghế đã thanh toán trong kỳ, mỗi ghế một lần. Hai chỉ số loại giao dịch demo. Hoàn tiền được phản ánh ở doanh thu. |
| **TV2 — Buses** | Đặt `DASHBOARD_BUSES_STATS_URL` là URL endpoint, ví dụ `https://buses.example/buses/stats`. `GET` trả `{ "activeBuses": 3 }`. Chỉ số đếm xe có trạng thái `ACTIVE` tại lúc yêu cầu. |
| **TV3 — Employees** | Đếm số hồ sơ theo trạng thái qua Spring Data JPA. `current` bằng `working + onLeave`. `resigned` là số hồ sơ đã nghỉ việc giữ lại để tra cứu lịch sử. |
| **TV4 — Auth** | Nhóm cần thống nhất JWT `ADMIN` dùng khi gọi các API nguồn. Dashboard chuyển tiếp Bearer token đến hai URL nguồn cấu hình. Nếu các service kiểm tra `aud` riêng, token cần bao gồm các audience tương ứng. Dùng URL đã xác minh và HTTPS khi nguồn chạy ngoài môi trường local. |

Khi kỳ thống kê rỗng, upstream trả `0` cho các trường tương ứng. Thiếu cấu hình, nguồn không phản hồi hoặc trả dữ liệu sai hợp đồng thì Dashboard trả `503` kèm tên nguồn. CRUD nhân viên vẫn chạy khi các nguồn Dashboard chưa được cấu hình.

| Thao tác | File | Lý do và hệ quả nếu thiếu |
| --- | --- | --- |
| Tạo | [DashboardController.java](src/main/java/com/booking/employee/dashboard/DashboardController.java) | Nhận kỳ báo cáo và JWT cho `GET /dashboard/stats`. Thiếu controller thì Spring không có route xử lý. |
| Tạo | [DashboardService.java](src/main/java/com/booking/employee/dashboard/DashboardService.java) | Kiểm tra kỳ báo cáo, đổi mốc ngày Việt Nam sang UTC và ghép bốn chỉ số. Thiếu lớp này thì controller không biên dịch. |
| Tạo | [DashboardSources.java](src/main/java/com/booking/employee/dashboard/DashboardSources.java) | Gọi Orders và Buses, kiểm tra dữ liệu, giới hạn thời gian chờ và xử lý lỗi nguồn. Thiếu lớp này thì module không biên dịch. |
| Sửa | [EmployeeRepository.java](src/main/java/com/booking/employee/repository/EmployeeRepository.java) | Đếm nhóm trạng thái trong một truy vấn tại PostgreSQL. Thiếu truy vấn thì lớp nghiệp vụ không thể lấy thống kê nhân sự. |
| Sửa | [EmployeeService.java](src/main/java/com/booking/employee/service/EmployeeService.java) | Tính số nhân sự hiện tại và số theo trạng thái. Thiếu phương thức này thì Dashboard không lấy được dữ liệu qua lớp nghiệp vụ Employees. |
| Sửa | [SecurityConfig.java](src/main/java/com/booking/employee/config/SecurityConfig.java) | Cho `ADMIN` gọi `GET /dashboard/stats`. Nếu bỏ quy tắc, cấu hình từ chối các đường dẫn còn lại sẽ chặn cả `ADMIN`. |
| Sửa | [application.yml](src/main/resources/application.yml) | Khai báo hai URL nguồn để cấu hình khi TV1 và TV2 sẵn sàng. URL trống khiến Dashboard trả `503`. |
| Tạo | [dashboard-api-smoke.cjs](tests/dashboard-api-smoke.cjs) | Chạy JAR với nguồn giả lập và gọi cả bộ kiểm thử Employees. Thiếu file thì cần kiểm thử thủ công cách tổng hợp và xử lý lỗi. |

## Dashboard bước 2 — Rà soát phần TV3

| Phần việc | Kết quả rà soát |
| --- | --- |
| Employees và phân quyền | Kiểm tra CRUD, dữ liệu không hợp lệ, trùng MSNV và số điện thoại, JWT sai và vai trò bị từ chối. Bổ sung `PATCH /employees/{id}/status` vì nghiệp vụ nghỉ phép đã có ở giao diện. Dùng `{ "status": "ON_LEAVE" }` để nghỉ phép và `WORKING` để quay lại. `DELETE` vẫn dùng cho nghỉ việc, giữ hồ sơ. |
| Hỗ trợ phân công | Bổ sung `GET /employees/{id}/driver-eligibility` để TV2 kiểm tra bằng JWT `ADMIN`. Kết quả `{ "eligible": true }` yêu cầu hồ sơ đang `WORKING` và có chức vụ `Tài xế` hoặc `Driver`. ID không tồn tại trả `404`. Trip Service sở hữu kiểm tra trùng lịch và cần thống nhất quy tắc xử lý tài xế nghỉ khi còn chuyến. |
| Dashboard | Backend có API và hợp đồng nguồn. Tích hợp thật phụ thuộc API của TV1, TV2 và JWT chung với TV4. |
| Giao diện và báo cáo | Hai màn hình trong `FE/` dùng dữ liệu mẫu. Bản `FE/frontend/` dùng API Next.js. Việc chuyển sang Spring Boot cần thống nhất hợp đồng dữ liệu và JWT khi tích hợp giao diện. Lịch sử này ghi phần nghiệp vụ, API và kiểm thử của TV3 để đưa vào báo cáo nhóm. |

| Thao tác | File | Lý do và hệ quả nếu thiếu |
| --- | --- | --- |
| Sửa | [EmployeeController.java](src/main/java/com/booking/employee/controller/EmployeeController.java) | Đăng ký hai API hỗ trợ nghỉ phép và kiểm tra tài xế. Thiếu thay đổi này thì các API mới trả `404`. |
| Sửa | [EmployeeService.java](src/main/java/com/booking/employee/service/EmployeeService.java) và [Employee.java](src/main/java/com/booking/employee/model/Employee.java) | Kiểm tra chức vụ, áp dụng trạng thái nghỉ phép trong giao dịch và ngăn mở lại hồ sơ đã nghỉ việc. Thiếu phần nghiệp vụ thì API mới không biên dịch hoặc không cập nhật đúng trạng thái. |
| Sửa | [employee-api-smoke.ps1](tests/employee-api-smoke.ps1) | Kiểm tra điều kiện phân công trước và sau khi đổi trạng thái hoặc chức vụ. Thiếu thay đổi này thì bài kiểm thử chưa bao phủ hai API mới. |
| Sửa | [phan-tich-du-an-dat-ve-xe.md](../../phan-tich-du-an-dat-ve-xe.md) và [LICH-SU.md](LICH-SU.md) | Ghi API bổ sung, hợp đồng các bên và các phần còn phụ thuộc tích hợp. |

**Kiểm tra.** `mvn package` thành công. Bộ kiểm thử HTTP chạy đạt trên PostgreSQL 18.3 tạm với JWT thử và hai nguồn HTTP giả lập. Đã kiểm tra chuyển mốc giờ Việt Nam, kỳ rỗng, dữ liệu nguồn sai, lỗi kết nối và quyền truy cập. CRUD, nghỉ phép và kiểm tra tài xế vẫn chạy khi chưa cấu hình nguồn Dashboard. Ba bộ kiểm thử nghiệp vụ, điều phối và tài chính của `FE/frontend` chạy đạt 30 ca.

Để chạy lại, dùng Java 21, Node.js, PowerShell 7, PostgreSQL tạm đã nạp [script-db.txt](../../script-db.txt) và cấu hình `SPRING_DATASOURCE_*`, `EMPLOYEE_JWT_*`, `EMPLOYEE_TEST_*_TOKEN` như phần token thử ở trên. Chạy từ `BE/employee-service`.

```powershell
mvn package
node tests/dashboard-api-smoke.cjs
```

## Bước 5 — Đối chiếu sáu chương Spring Boot

| Chương | Minh chứng trong Employee Service |
| --- | --- |
| 1. Kiến trúc Spring Boot | [`@SpringBootApplication`](src/main/java/com/booking/employee/EmployeeServiceApplication.java) bật component scan và auto-configuration. Spring quản lý controller, service, mapper và repository rồi inject các dependency qua constructor. |
| 2. RESTful API | [EmployeeController](src/main/java/com/booking/employee/controller/EmployeeController.java) dùng `GET`, `POST`, `PUT`, `PATCH`, `DELETE`. Thêm `GET /employees/{id}` để đọc chi tiết và làm đích của header `Location` khi `POST` trả `201`. `DELETE` chuyển hồ sơ sang `RESIGNED` và trả `204` với thân rỗng. |
| 3. Validation, Enum và Response | [`EmployeeRequest`](src/main/java/com/booking/employee/dto/EmployeeRequest.java) dùng Bean Validation để chặn trường rỗng, quá dài hoặc chứa ký tự NUL trước khi ghi DB. `PATCH` nhận enum `EmployeeStatus`. [`ApiResponse`](src/main/java/com/booking/employee/dto/ApiResponse.java) đặt dữ liệu thành công của Employees và Dashboard trong `data`. |
| 4. Exception Handling | [`GlobalExceptionHandler`](src/main/java/com/booking/employee/controller/GlobalExceptionHandler.java) dùng `@RestControllerAdvice` để trả lỗi RFC 9457, kèm danh sách `errors` theo trường khi Bean Validation thất bại. [Cấu hình bảo mật](src/main/java/com/booking/employee/config/SecurityConfig.java) chuyển lỗi `401` và `403` vào cùng cơ chế và giữ header Bearer. |
| 5. Lombok và MapStruct | [`pom.xml`](pom.xml) cấu hình annotation processors. Lombok sinh getter và constructor. [`EmployeeMapper`](src/main/java/com/booking/employee/mapper/EmployeeMapper.java) sinh mã chuyển từ request DTO sang Entity và từ Entity sang response DTO khi biên dịch để API không cần serialize entity JPA. |
| 6. JPA và Hibernate | [`Employee`](src/main/java/com/booking/employee/model/Employee.java) ánh xạ bảng PostgreSQL và lưu enum theo tên. [`EmployeeRepository`](src/main/java/com/booking/employee/repository/EmployeeRepository.java) khóa bản ghi trong giao dịch cập nhật và đếm theo trạng thái bằng một truy vấn JPQL `GROUP BY` tại DB. |

Client gọi Spring Boot đọc phản hồi thành công từ `data`. Lỗi dùng `application/problem+json` với `status` và `detail`. Chạy lại [bộ kiểm thử HTTP](tests/dashboard-api-smoke.cjs) bằng lệnh trên với PostgreSQL tạm có bảng `employees` theo [migration V1](../booking-service/src/main/resources/db/migration/V1__create_tables.sql). Bộ kiểm thử Dashboard cũng chạy [bộ kiểm thử Employees](tests/employee-api-smoke.ps1).

**Kiểm tra.** `mvn package` và cả hai bộ kiểm thử HTTP đều đạt trên JDK 21 và PostgreSQL 18.3 tạm. Dữ liệu mẫu có đủ `WORKING`, `ON_LEAVE` và `RESIGNED`. Dashboard gọi Orders và Buses giả lập. Trên Windows, đặt `JAVA_HOME` trỏ đến JDK 21 để bộ kiểm thử khởi chạy và dừng đúng tiến trình Java.
