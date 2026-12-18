# Chạy và test dự án đặt vé xe

Cần **Node.js 24** và **Docker Desktop đang chạy**. Mở PowerShell ở thư mục gốc dự án, rồi chạy:

```powershel
docker compose --env-file BE/.env.example -f BE/compose.yaml up --build --wait
npm.cmd run install:fe
npm.cmd --prefix FE/frontend test
npm.cmd run dev
```
chạy file seed: node --env-file=BE/.env BE/db/seed-demo.cjs
Mở [trang đăng nhập quản trị](http://localhost:3000/admin/login). Tài khoản ADMIN dùng để test trên máy cá nhân:

- Tên đăng nhập `admin-root`
- Mật khẩu `admin123`

Auth tạo tài khoản khi khởi động lần đầu với tên này. Nếu tài khoản đã tồn tại, dùng mật khẩu đã đặt trước đó.

1. Trong [Quản lý chuyến xe](http://localhost:3000/admin/trips), tạo chuyến mở bán với giờ xuất bến trong tương lai, giờ kết thúc, xe đang hoạt động và tài xế còn trống. Ghi lại ID chuyến.
2. Trong [Quản lý đơn vé](http://localhost:3000/admin/orders), chọn **Tạo đơn tại quầy**. Nhập ID chuyến, ghế `1A1`, tên `Khách Test`, số `0901234567`, chọn **Tiền mặt** rồi tạo đơn. Kiểm tra đơn có mã đặt chỗ và trạng thái **Đã thanh toán**.

Dừng frontend bằng `Ctrl+C`, rồi dừng backend:

```powershell
docker compose --env-file BE/.env.example -f BE/compose.yaml down
```
