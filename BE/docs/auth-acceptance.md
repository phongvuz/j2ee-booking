# Nghiệm thu AuthService — 01/12/2026

## Kiểm tra Google qua frontend — 02/12/2026

- Frontend production build và 29 test frontend đều qua. Đã bỏ import `FaBus` thừa đang chặn TypeScript build.
- `node BE/tests/auth-integration.cjs --web --eureka --no-build` chạy thành công với
  Next.js, năm JAR thật, PostgreSQL riêng và Google OIDC mô phỏng; 76 kiểm tra HTTP của
  bộ Auth/ownership qua, cùng các kiểm tra HTTP frontend.
- Đã kiểm tra nút Google, đăng nhập về Hồ sơ, cookie access/refresh HttpOnly/SameSite=Lax,
  xóa cookie verifier, callback lỗi/thiếu verifier/dùng lại và thông báo cần liên kết tài khoản.
- Bộ kiểm thử vẫn kiểm chữ ký/issuer/audience/expiry/nonce/state, PKCE và mã một lần;
  Google không tự cấp quyền quản trị. Các tiến trình thử và PostgreSQL đã dừng.
- Log: `.local-integration/2026-12-02T05-56-32-532Z/` (UTC).

Chưa kiểm chứng với Gmail thật: chủ dự án chưa tạo OAuth Client trên Google Cloud.
Đã chuẩn bị `BE/.env` và `FE/frontend/.env.local` tại máy, được Git bỏ qua; Google
giữ tắt đến khi có Client ID/Secret thật. Hướng dẫn tạo client, hai callback và bật
Compose nằm trong [AuthService README](../AuthService/README.md#cấu-hình-đăng-nhập-google).

## Kiểm tra lại sau khi ghép main

Đã ghép Auth với cấu trúc package Booking/Employee mới và giữ VNPay/SMTP của main.
Migration Auth chuyển từ V6 sang V11; V1–V10 của main được giữ nguyên.

- Build sạch bốn service: **90 JUnit** (Auth 3, Trip 43, Booking 44), không lỗi/bỏ qua.
- `node BE/tests/integration.cjs --no-build`: **137 HTTP/đồng thời**, gồm VNPay và SMTP mô phỏng.
- `node BE/tests/auth-integration.cjs --no-build`: **55 HTTP Auth/quyền chủ đơn**, gồm Google OIDC mô phỏng.
- URL `/api/v1/customer/orders` dùng chung nghiệp vụ đơn/vé/hoàn tiền mới; chủ đơn lấy từ JWT.
- Compose đã kiểm tra cấu hình Booking tin issuer/JWKS của AuthService; chưa chạy container.
- `git diff --cached --check` không có lỗi. Các JVM/PostgreSQL thử đã dừng.

Log build: `.local-integration/2026-11-30T19-42-26-842Z/`.
Log HTTP: `.local-integration/2026-11-30T19-44-56-660Z/` và
`.local-integration/2026-11-30T19-45-14-951Z/` (UTC, tương ứng 01/12 giờ Việt Nam).
Chỉ dùng PostgreSQL thử riêng. Database đã chạy migration nhánh Auth/Trip cũ cần
đối chiếu lịch sử trước khi nâng cấp theo [BE README](../README.md); không tự động repair/reset.

Các mục dưới ghi nhận lần nghiệm thu trước khi ghép main.

## Đăng nhập tài khoản

Đã kiểm tra đăng ký CLIENT, không nhận quyền ADMIN từ body, username/email trùng
khác hoa thường, validation mật khẩu Unicode theo byte UTF-8, lưu BCrypt cost 12,
đăng nhập username/email và thông báo chung khi sai tài khoản/mật khẩu.

## Đăng nhập Google

Đã chạy OAuth Authorization Code qua Spring Security và OIDC provider thử nghiệm:
state, nonce, PKCE phía Google, xác minh chữ ký/issuer/audience/expiry và email_verified.
Đã kiểm tra code exchange một lần có hạn/PKCE, sai verifier, code hết hạn và hai lần
exchange đồng thời. URL callback không chứa access/refresh token.

Đã kiểm tra Google subject ổn định khi đổi email, không tự ghép khi trùng email,
liên kết bằng JWT + mật khẩu hiện tại, giữ nguyên userId, từ chối chuyển Google identity
đang thuộc tài khoản khác. Cookie OAuth không đủ để gọi API được bảo vệ.

## JWT và phiên đăng nhập

Đã kiểm tra JWT RS256/JWKS, claim userId/sub/role/audience/issuer/hạn, token bị sửa,
khóa RSA tự sinh có thể ký JWT và public key đọc lại có thể xác minh chữ ký.
Đã kiểm tra refresh rotation, phát hiện token dùng lại và thu hồi family, refresh
đồng thời, logout và tài khoản BLOCKED. Restart Auth giữ nguyên khóa và token đã phát.
Đã kiểm tra login mật khẩu vẫn hoạt động khi Google bị tắt và không có client credentials.

## Phân quyền

Đã kiểm tra ADMIN/CLIENT trên Auth, Trip, Booking, Employee và Dashboard qua HTTP thật.
Khách không được gọi API quản trị hoặc tự xác nhận thanh toán; khách chỉ thấy danh sách
vé của mình, không xem/hủy vé người khác, không giả mạo chủ đơn bằng userId trong body.
Khách tự hủy sau giờ xuất bến bị từ chối và đơn vẫn giữ PENDING; kiểm tra thời gian/trạng
thái được thực hiện khi đã khóa chuyến, cùng quy tắc khóa với vòng đời chuyến.

## Kết quả chạy

- **76 test JUnit**: Auth 3, Trip 43, Booking 30; không lỗi/không bỏ qua.
- **180 kiểm tra HTTP/đồng thời** với bốn JAR và PostgreSQL 18.3 riêng: đã qua.
- Employee API smoke và Dashboard API smoke: đã qua.
- Google sai chữ ký/issuer/audience/hạn/nonce/state và callback/link/exchange: đã qua.
- `docker compose --env-file BE/.env.example -f BE/compose.yaml config --quiet`: đã qua.
- `git diff --check`: đã qua.
- Toàn bộ JVM/PostgreSQL thử đã dừng sau khi hoàn tất.

Lượt build sạch và tích hợp: `node BE/tests/integration.cjs`.
Sau kiểm thử bổ sung khóa tự sinh và chặn hủy muộn, đã chạy Maven package của Auth,
Maven clean package của Booking, rồi `node BE/tests/integration.cjs --no-build`.
Log HTTP cuối: `.local-integration/2026-11-30T19-13-36-323Z/` (tên thư mục dùng UTC,
tương ứng ngày 01/12/2026 giờ Việt Nam). Log build đầy đủ trước đó:
`.local-integration/2026-11-30T19-01-37-074Z/`; báo cáo JUnit tại target/surefire-reports
của từng service. Host Java 24, biên dịch release 21.

## Cấu hình và phạm vi bàn giao

Compose đã thay local-auth bằng AuthService thật và thêm volume giữ khóa; lượt này
kiểm cấu hình Compose và chạy các JAR trực tiếp, chưa chạy container Compose.
Google thật cần GOOGLE_CLIENT_ID/SECRET và redirect URI trong Google Cloud;
không dùng credentials cá nhân trong bộ kiểm thử tự động.

FE vẫn dùng Prisma. Backend đã cung cấp hợp đồng để ghép BFF/cookie/callback, chưa
chuyển hai bản FE. Logout thu hồi refresh session; JWT đã phát vẫn có thể được các
resource service chấp nhận đến hết hạn ngắn đã cấu hình, như mô tả trong README.

Hướng dẫn chạy, API và đọc code: [AuthService README](../AuthService/README.md).
