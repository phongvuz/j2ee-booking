# AuthService — đăng nhập và phân quyền

Ứng dụng Spring Boot 4.2.0, Java 21, cổng mặc định **8090**. Giữ phiên bản Spring Boot
của khung ứng dụng đã tạo. Auth dùng PostgreSQL chung với Booking để giữ nguyên
`users.id` và mọi `orders.user_id` hiện có.

## Chạy trên máy cá nhân

Trong terminal tại `BE/AuthService`, khai báo database rồi chạy Maven:

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5432/booking'
$env:DB_USERNAME = 'booking'
$env:DB_PASSWORD = '<mat-khau-database>'
$env:AUTH_ISSUER = 'http://localhost:8090'
$env:AUTH_PUBLIC_URL = 'http://localhost:8090'
$env:AUTH_ADMIN_USERNAME = 'admin-root'
$env:AUTH_ADMIN_PASSWORD = '<mat-khau-quan-tri-it-nhat-12-ky-tu>'
$env:AUTH_ADMIN_EMAIL = 'admin@example.com'
mvn spring-boot:run
```

Không có mật khẩu ADMIN mặc định. Bootstrap chỉ tạo tài khoản chưa tồn tại; không
ghi đè mật khẩu hoặc nâng quyền một CLIENT có cùng tên. Các user `admin/client01`
trong seed V2 giữ nguyên ID và mật khẩu mẫu cũ; không dùng các hash mẫu đó để đăng nhập.
Chọn tên bootstrap mới như `admin-root`, rồi bỏ biến mật khẩu bootstrap sau khi đã tạo.

Private key RSA được tạo tại `.local-keys/auth-rsa.json`, không đưa vào Git/Docker image.
Giữ file này khi khởi động lại; các service lấy public key qua
`GET /.well-known/jwks.json`. Có thể đổi vị trí bằng `AUTH_KEY_FILE`. Compose dùng
volume `auth_keys`; không xóa volume khi chỉ nâng phiên bản ứng dụng.

## API và phân quyền

| Method | URL | Quyền | Kết quả |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | Công khai | Tạo CLIENT và trả bộ token, 201 |
| POST | `/api/auth/login` | Công khai | Đăng nhập bằng username hoặc email + mật khẩu |
| POST | `/api/auth/refresh` | Có refresh token | Xoay vòng refresh token, trả bộ token mới |
| POST | `/api/auth/logout` | Có refresh token | Thu hồi family của phiên đó, 204; gọi lại an toàn |
| GET | `/api/auth/me` | JWT ADMIN/STAFF/CLIENT | Hồ sơ của chính người đăng nhập |
| GET | `/api/auth/providers` | Công khai | Cách đăng nhập đang bật |
| GET | `/api/auth/google/start?codeChallenge=...` | Công khai | Bắt đầu đăng nhập Google |
| POST | `/api/auth/google/exchange` | Có code + verifier | Đổi mã một lần lấy bộ token |
| POST | `/api/auth/google/link/start` | JWT + mật khẩu hiện tại | Bắt đầu liên kết Google với tài khoản mật khẩu |
| GET | `/api/admin/users?page=0&size=20` | ADMIN | Hồ sơ phân trang; không có hash/token |
| PATCH | `/api/admin/users/{id}/role` | ADMIN | Đổi CLIENT ↔ STAFF và thu hồi refresh token |
| GET | `/.well-known/jwks.json` | Công khai | Chỉ khóa công khai |
| GET | `/api/auth/health` | Công khai | Kiểm tra service |

Đăng ký:

```json
{
  "username": "nguyenvana",
  "email": "vana@example.com",
  "fullName": "Nguyễn Văn A",
  "password": "Mot-khau-manh-1234"
}
```

Đăng nhập: `{"username":"nguyenvana","password":"Mot-khau-manh-1234"}`.
Có thể dùng email thay username. Username/email so khớp không phân biệt hoa thường.
Username mới gồm 3–50 ký tự chữ/số/dấu chấm/gạch dưới/gạch ngang, không có `@`.
Mật khẩu giữ nguyên khoảng trắng và chữ hoa/thường, tối thiểu 12 ký tự, tối đa
72 **byte UTF-8** trước khi dùng BCrypt cost 12. Không cắt mật khẩu dài rồi đem so sánh.

Response gồm `accessToken`, `tokenType: Bearer`, `expiresIn`, `refreshToken`, `user`.
API nhận JSON và JWT qua Authorization; không tin cookie OAuth để cấp quyền gọi API.
Thiếu/sai token trả 401; thiếu quyền trả 403; validation 400; dữ liệu trùng 409.
Lỗi dùng ProblemDetail, validation có thêm `errors` theo trường.

## JWT, refresh và đăng xuất

JWT RS256 có `sub = users.id`, `userId`, `role`, `version`, `iss`, `aud`, `iat`, `exp`,
`jti`. Audience gồm auth-service, trip-service, booking-service, employee-service,
để JWT ADMIN có thể đi qua Dashboard đến các nguồn HTTP. Phân quyền vẫn kiểm `role`.
Trường role/status trong request đăng ký không cấp thêm quyền: tài khoản mới luôn CLIENT.

Access token mặc định 15 phút. Refresh token là 32 byte ngẫu nhiên, mặc định 30 ngày;
database chỉ lưu SHA-256 của nó. Refresh thành công thu hồi token cũ và cấp token mới.
Dùng lại token cũ thu hồi cả family, kể cả token vừa xoay; BFF cần gom các lần refresh
đồng thời của cùng phiên thành một lời gọi. Logout thu hồi family của phiên tương ứng.

Access token đã phát vẫn có thể được các resource service chấp nhận đến hết hạn
15 phút; logout không tự biến JWT đó thành token chưa từng tồn tại. AuthService đọc
lại user hiện tại khi trả hồ sơ/quản trị và từ chối tài khoản BLOCKED khi login/refresh.
Các session đăng nhập khác có family riêng. Không trả refresh token/private key trong
hồ sơ hoặc JWKS. BFF nên giữ token ở server hoặc cookie HttpOnly phù hợp; không đưa
token vào URL, localStorage hay biến `NEXT_PUBLIC_*`.

`family` là chuỗi refresh token thuộc cùng một lần đăng nhập. Quyền ADMIN/STAFF/CLIENT của
tài khoản khác với chức vụ Driver/Tài xế trong hồ sơ Employee; chức vụ không tự cấp quyền API.

## Cấu hình đăng nhập Google

Tạo OAuth client loại **Web application** trong Google Cloud, thiết lập consent screen
và redirect URI chính xác:

```text
http://localhost:8090/login/oauth2/code/google
```

Sau đó đặt biến môi trường và khởi động lại AuthService:

```powershell
$env:GOOGLE_LOGIN_ENABLED = 'true'
$env:GOOGLE_CLIENT_ID = '<client-id>'
$env:GOOGLE_CLIENT_SECRET = '<client-secret>'
$env:AUTH_FRONTEND_CALLBACK_URL = 'http://localhost:3000/auth/callback'
```

Khi chưa có cấu hình, đăng nhập mật khẩu vẫn hoạt động; providers báo google=false,
API Google trả 503. Không dùng giá trị client thử nghiệm của test để gọi Google thật.
Auth dùng Spring Security OAuth2 Login với Authorization Code, chỉ xin openid/email/profile.
[Spring OAuth2 Login](https://docs.spring.io/spring-security/reference/servlet/oauth2/login/core.html),
[cấu hình Google](https://developers.google.com/identity/openid-connect/openid-connect).

Luồng để FE/BFF ghép:

1. BFF sinh `codeVerifier` ngẫu nhiên (43–128 ký tự chuẩn PKCE), giữ ở server hoặc
   cookie HttpOnly của phiên đó. Tính `codeChallenge = base64url(SHA256(codeVerifier))`.
2. Chuyển trình duyệt đến `/api/auth/google/start?codeChallenge=<challenge>`.
3. Spring quản lý state, nonce, PKCE cho lượt đi qua Google và xác minh ID token.
4. Auth redirect về URL frontend **cố định** có `?code=<ma-mot-lan>`, hoặc `?error=<ma-loi>`.
   Mã có hạn 60 giây. URL không chứa access/refresh token.
5. BFF POST `/api/auth/google/exchange` với `{"code":"...","codeVerifier":"..."}`;
   lưu bộ token nhận được và xóa verifier. Mã đã dùng/đã hết hạn/sai verifier trả 401.

HttpSession chỉ tồn tại tạm cho lượt Google, rồi bị xóa sau callback. Next.js xử lý `/auth/callback` và giữ token trong cookie HttpOnly.

## Liên kết hai cách đăng nhập

`users` lưu tài khoản nội bộ. `user_identities` lưu Google subject và userId liên kết.
Nhận diện Google bằng `sub`, không dùng email làm khóa liên kết; đổi email Google
không làm đổi userId. [Quy ước Google](https://developers.google.com/identity/openid-connect/openid-connect).

Google mới chưa có liên kết được tạo CLIENT với passwordHash NULL. Nếu email đã thuộc
tài khoản cũ, callback trả `account_link_required`, không tự ghép vào tài khoản đó.
Người dùng đăng nhập tài khoản cũ trước, rồi:

1. BFF sinh verifier/challenge mới.
2. POST `/api/auth/google/link/start` với Bearer JWT và
   `{"password":"<mat-khau-hien-tai>","codeChallenge":"..."}`.
3. Điều hướng đến `authorizationUrl` trả về, đăng nhập Google, rồi exchange với verifier.

Sau liên kết, hai cách đăng nhập trả cùng userId. Google identity đã liên kết với người
khác không được chuyển sang user hiện tại. Email Google phải được Google xác minh.

## Quyền của khách trong Booking

JWT CLIENT gọi `/api/v1/customer/orders` để đặt/xem danh sách vé của chính mình,
`GET/DELETE /api/v1/customer/orders/{id}` để xem/hủy vé của mình. Server lấy userId từ
`sub`, không nhận userId của khách khác từ body. Đơn của người khác trả 404.
Khách chỉ tự hủy trước giờ xuất bến của chuyến OPEN; việc kiểm tra diễn ra dưới khóa
chuyến để không đua với thao tác xuất bến. Trường hợp khác cần quản trị xử lý.
API `/api/v1/orders` và pay vẫn yêu cầu ADMIN. Trip/Bus/Employee/Dashboard quản trị
vẫn yêu cầu ADMIN. Tra cứu công khai PNR + điện thoại giữ nguyên hợp đồng cũ.

## Migration và kiểm thử

Migration nằm tập trung tại `BE/booking-service/src/main/resources/db/migration/`.
Maven đóng gói cùng nguồn SQL vào AuthService; Auth và Booking dùng chung lịch sử
Flyway. V11 giữ ID, cho passwordHash nullable, bổ sung hồ sơ, identity, refresh và mã OAuth.
Không sửa V1–V10 đã áp dụng. Username/email khác hoa thường bị chặn bằng unique index;
database cũ có username chỉ khác hoa thường cần đối soát trước khi áp dụng V11.

Chạy `mvn test` tại AuthService cho kiểm thử khóa, mật khẩu và PKCE.
Chạy `node BE/tests/auth-integration.cjs` từ gốc repo để build sạch và chạy **bốn JAR thật**
với PostgreSQL riêng. Bộ test kiểm password, JWT/JWKS, refresh/reuse/logout, role,
quyền chủ đơn và toàn bộ OAuth callback/link/exchange với OIDC provider thử nghiệm.
Các ca Google lỗi kiểm chữ ký, issuer, audience, hạn, nonce, state, verifier và code dùng lại.
Google thật cần credentials của dự án; bộ test tự động không đăng nhập tài khoản Google cá nhân.

Đọc code: `AuthController` → `AuthService`/`GoogleAccountService` → repository.
`TokenService` phát JWT/lưu hash refresh, `AuthCodeService` quản lý mã một lần,
`SecurityConfig` đặt quyền cho endpoint, `GoogleLoginHandler` xử lý kết quả OAuth.

Kết quả kiểm thử và phạm vi bàn giao: [nghiệm thu AuthService](../docs/auth-acceptance.md).

Sau khi ghép main, Booking nhận BOOKING_JWT_ISSUER và BOOKING_JWT_JWKS_URI.
Các package Booking đã đổi sang common/order/payment/trip; URL khách giữ tương thích.
Nếu database đã chạy V6 Auth cũ, đối chiếu lịch sử trước khi áp dụng dãy V1–V11 mới.
