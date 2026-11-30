# Nghiệm thu AuthService — 01/12/2026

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
