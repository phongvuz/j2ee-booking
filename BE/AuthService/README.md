# AuthService — đăng nhập và phân quyền

Ứng dụng Spring Boot 4.2.0, Java 21, cổng mặc định **8090**. Giữ phiên bản Spring Boot
của khung ứng dụng đã tạo. Auth sở hữu database `auth_db`. Booking giữ `userId` đã cấp và kiểm tra tài khoản qua API nội bộ.

## Chạy trên máy cá nhân

Trong terminal tại `BE/AuthService`, khai báo database rồi chạy Maven:

```powershell
$env:DB_URL = 'jdbc:postgresql://localhost:5434/auth_db'
$env:DB_USERNAME = 'auth_app'
$env:DB_PASSWORD = '<mat-khau-database>'
$env:AUTH_ISSUER = 'http://localhost:8090'
$env:AUTH_PUBLIC_URL = 'http://localhost:8090'
$env:AUTH_ADMIN_USERNAME = 'admin-root'
$env:AUTH_ADMIN_PASSWORD = '<mat-khau-quan-tri-it-nhat-6-ky-tu>'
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
| PATCH | `/api/admin/users/{id}/status` | ADMIN | Đặt `BLOCKED` hoặc `ACTIVE` cho CLIENT/STAFF và thu hồi refresh token khi trạng thái đổi |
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
Mật khẩu giữ nguyên khoảng trắng và chữ hoa/thường, tối thiểu 6 ký tự, tối đa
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
Khóa tài khoản có hiệu lực ngay tại AuthService và các luồng web kiểm tra `/api/auth/me`.
Các session đăng nhập khác có family riêng. Không trả refresh token/private key trong
hồ sơ hoặc JWKS. BFF nên giữ token ở server hoặc cookie HttpOnly phù hợp; không đưa
token vào URL, localStorage hay biến `NEXT_PUBLIC_*`.

`family` là chuỗi refresh token thuộc cùng một lần đăng nhập. Quyền ADMIN/STAFF/CLIENT của
tài khoản khác với chức vụ Driver/Tài xế trong hồ sơ Employee; chức vụ không tự cấp quyền API.

## Cấu hình đăng nhập Google

### Tạo OAuth Client cho lần chạy thật

1. Mở [Google Cloud Console](https://console.cloud.google.com/), chọn hoặc tạo project cho đồ án.
2. Vào **Google Auth Platform → Branding**, điền tên ứng dụng, email hỗ trợ và email liên hệ.
3. Trong **Audience**, chọn External nếu dùng tài khoản Gmail cá nhân; thêm Gmail demo vào Test users khi dùng chế độ Testing.
4. Vào **Clients → Create client → Web application**, đặt tên `Booking local`.
5. Thêm **Authorized redirect URIs** đúng địa chỉ callback của AuthService bên dưới,
   rồi lưu Client ID và Client Secret vào `BE/.env`.

[Hướng dẫn tạo client của Google](https://developers.google.com/workspace/guides/create-credentials#oauth-client-id),
[cấu hình Google Auth Platform](https://support.google.com/cloud/answer/15544987).
Ứng dụng dùng ba scope `openid`, `email`, `profile` để lấy danh tính cơ bản.

Redirect URI đăng ký trong Google Cloud:

```text
http://localhost:8090/login/oauth2/code/google
```

Hai callback có nhiệm vụ riêng:

| Địa chỉ | Nơi cấu hình | Nhiệm vụ |
| --- | --- | --- |
| `http://localhost:8090/login/oauth2/code/google` | Google Cloud → Authorized redirect URIs | Google trả mã về Spring Security |
| `http://localhost:3000/auth/callback` | `AUTH_FRONTEND_CALLBACK_URL` trong backend | Auth trả mã một lần về Next.js để tạo phiên đăng nhập |

### Chạy bằng Compose và Next.js

Từ gốc repo, tạo file cấu hình nếu chưa có:

```powershell
if (!(Test-Path BE/.env)) { Copy-Item BE/.env.example BE/.env }
```

Điền **giá trị thật** trong `BE/.env` trước khi bật Google:

```dotenv
GOOGLE_LOGIN_ENABLED=true
GOOGLE_CLIENT_ID=<client-id-tu-google-cloud>
GOOGLE_CLIENT_SECRET=<client-secret-tu-google-cloud>
AUTH_PUBLIC_URL=http://localhost:8090
AUTH_FRONTEND_CALLBACK_URL=http://localhost:3000/auth/callback
```

Trong `FE/frontend/.env.local`, giữ cùng hostname với địa chỉ mở trình duyệt:

```dotenv
APP_ORIGIN=http://localhost:3000
AUTH_SERVICE_URL=http://127.0.0.1:8090
AUTH_PUBLIC_URL=http://localhost:8090
```

Client Secret chỉ đặt ở backend. Hai file `.env`/`.env.local` đã được Git bỏ qua.
Compose đọc `BE/.env` qua `--env-file`; Maven dùng các biến môi trường ở phần tiếp theo.

```powershell
docker compose --env-file BE/.env -f BE/compose.yaml up --build -d
Invoke-RestMethod http://localhost:8090/api/auth/providers
npm run dev
```

Providers phải trả `google: true`. Mở `http://localhost:3000/?auth=login`, chọn
**Đăng nhập bằng Google**, đăng nhập Gmail rồi kiểm tra `/profile` hiển thị đúng tài khoản.
Giữ `localhost` nhất quán trong URL trình duyệt và các callback để cookie OAuth được gửi đúng.

### Chạy AuthService bằng Maven

Đặt các biến sau trong terminal chạy AuthService rồi khởi động lại:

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

| Hiện tượng | Cách kiểm tra |
| --- | --- |
| Bấm nút Google và thấy thông báo chưa khả dụng | Kiểm tra AuthService và providers, điền đủ hai khóa, bật Google và khởi động lại Auth |
| `redirect_uri_mismatch` | URI trong Google Cloud phải khớp chính xác callback Auth ở cổng 8090 |
| `invalid_client` | Kiểm tra cặp Client ID/Secret thuộc cùng OAuth client Web application |
| Google báo không có quyền truy cập | Kiểm tra Audience và tài khoản demo trong Test users |
| Trở về trang đăng nhập sau callback | Kiểm tra `APP_ORIGIN`, callback frontend và hostname `localhost`; thử đăng nhập lại để có mã/verifier mới |
| Email đã có tài khoản | Đăng nhập mật khẩu rồi liên kết Google trong Hồ sơ; hệ thống giữ nguyên userId |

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
vẫn yêu cầu ADMIN. Tra cứu công khai theo PNR trả về trạng thái vé.

## Migration và kiểm thử

AuthService chạy migration riêng tại `src/main/resources/db/owned`.
Xem [cách chép dữ liệu từ database dùng chung cũ](../db/README.md).

Chạy `mvn test` tại AuthService cho kiểm thử khóa, mật khẩu và PKCE.
Chạy `node BE/tests/auth-integration.cjs` từ gốc repo để build sạch và chạy **bốn JAR thật**
với PostgreSQL riêng. Bộ test kiểm password, JWT/JWKS, refresh/reuse/logout, role,
quyền chủ đơn và toàn bộ OAuth callback/link/exchange với OIDC provider thử nghiệm.
Các ca Google lỗi kiểm chữ ký, issuer, audience, hạn, nonce, state, verifier và code dùng lại.
Google thật cần credentials của dự án; bộ test tự động không đăng nhập tài khoản Google cá nhân.

Trong package `account`, bắt đầu ở `controller/AuthController` cho đăng nhập,
`controller/AdminAccountController` cho quản trị hoặc `controller/InternalAccountController`
cho API nội bộ. Các controller gọi nghiệp vụ trong `service`. Entity JPA nằm trong
`entity`, truy vấn người dùng nằm trong `repository` và kiểu dữ liệu HTTP nằm trong `dto`.
`TokenService` phát JWT/lưu hash refresh, `AuthCodeService` quản lý mã một lần,
`SecurityConfig` đặt quyền cho endpoint, `GoogleLoginHandler` xử lý kết quả OAuth.

Kết quả kiểm thử và phạm vi bàn giao: [nghiệm thu AuthService](../docs/auth-acceptance.md).

Sau khi ghép main, Booking nhận BOOKING_JWT_ISSUER và BOOKING_JWT_JWKS_URI.
Các package Booking đã đổi sang common/order/payment/trip; URL khách giữ tương thích.
Dữ liệu V12 cũ có thể chép sang `auth_db` bằng [quy trình chuyển dữ liệu](../db/README.md).
