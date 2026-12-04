# Giao diện đặt vé

Khởi động [backend Spring Boot và PostgreSQL](../../BE/README.md) trước. Chạy ở gốc repo.

```powershell
npm run install:fe
npm run dev
```

Mở http://localhost:3000. Đăng nhập vận hành ở http://localhost:3000/admin/login bằng tài khoản ADMIN bootstrap từ `BE/.env`. Tạo hoặc mở bán chuyến có xe hoạt động, tài xế đang làm và giờ kết thúc hợp lệ. Tài khoản mới đăng ký là CLIENT. Trong Quản lý tài khoản, ADMIN cấp quyền STAFF cho nhân viên bán vé.

## Địa chỉ dịch vụ

Cấu hình tại `FE/frontend/.env.local` khi cổng hoặc hostname thực tế khác các giá trị mặc định.

| Biến | Mặc định |
| --- | --- |
| `APP_ORIGIN` | `http://localhost:3000` |
| `AUTH_SERVICE_URL` | `http://127.0.0.1:8090` |
| `AUTH_PUBLIC_URL` | `http://localhost:8090` |
| `TRIP_SERVICE_URL` | `http://127.0.0.1:8080` |
| `BOOKING_SERVICE_URL` | `http://127.0.0.1:8081` |
| `EMPLOYEE_SERVICE_URL` | `http://127.0.0.1:8082` |

Đăng nhập Google cần OAuth client loại Web application và cấu hình tại AuthService. Đặt `AUTH_FRONTEND_CALLBACK_URL` thành `APP_ORIGIN/auth/callback`. Google Cloud cần redirect URI `AUTH_PUBLIC_URL/login/oauth2/code/google`. [Cấu hình Google](../../BE/AuthService/README.md#cấu-hình-đăng-nhập-google)

Nút Google luôn hiện trong hộp đăng nhập khách hàng. Khi bấm, frontend kiểm tra `/api/auth/providers` và báo nếu Google chưa khả dụng. Với môi trường local,
mở trình duyệt bằng `http://localhost:3000` và dùng cùng hostname trong callback.
Điền Client ID/Secret tại `BE/.env`, rồi khởi động lại backend bằng Compose với
`--env-file BE/.env`; frontend giữ các URL dịch vụ trong `.env.local`.

Thanh toán VNPay cần thông tin Sandbox và địa chỉ IPN HTTPS công khai trỏ vào Booking. Return URL trỏ vào `APP_ORIGIN/success`. Khi giao dịch cần đối soát, nhân viên hoàn tiền trong cổng VNPay rồi ghi nhận chứng từ ở màn Thanh toán và đối soát. [Cấu hình VNPay và SMTP](../../BE/booking-service/A4-VNPAY.md)

## Kiểm thử

Chạy `npm test`, `npm run lint` và `npm run build` trong thư mục này. Sau khi build xong, chạy `node BE/tests/auth-integration.cjs --web` từ gốc repo để kiểm luồng Next.js với PostgreSQL riêng và Google/VNPay mô phỏng.
