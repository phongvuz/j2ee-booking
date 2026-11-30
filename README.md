# j2ee-booking

Dự án đặt vé xe, tách riêng frontend và backend.

```text
j2ee-booking/
├── FE/                  # Frontend Next.js 16, React 19, TypeScript
│   ├── app/             # Trang client, admin và dữ liệu mẫu
│   ├── public/          # Tài nguyên tĩnh
│   ├── package.json
│   └── package-lock.json
├── BE/                  # Backend độc lập
│   ├── booking-service/ # Đơn vé, tiền thu/hoàn, Flyway
│   ├── AuthService/     # Đăng nhập mật khẩu/Google, JWT và phân quyền
│   ├── employee-service/ # Nhân sự và Dashboard
│   └── TripService/     # Spring Boot quản lý xe và chuyến đi
│       ├── src/main/    # Mã nguồn và cấu hình PostgreSQL
│       ├── src/test/    # Kiểm thử tích hợp API
│       └── README.md    # Hướng dẫn chạy và tài liệu API
└── package.json         # Lệnh tiện ích chạy FE từ thư mục gốc
```

## Frontend

Cài Node.js và npm tương thích với Next.js 16. Chạy từ thư mục gốc:

```sh
npm run install:fe
npm run dev
```

Mở http://localhost:3000. Các lệnh khác: `npm run lint`, `npm run build`,
`npm run start` (sau khi build).

Có thể vào `FE/` rồi chạy trực tiếp `npm ci`, `npm run dev`, `npm run lint`,
`npm run build` hoặc `npm run start`. Dependencies và lockfile nằm trong `FE/`.
Đặt biến môi trường frontend tại `FE/.env.local` khi cần.

## Backend

Backend hiện gồm **TripService** (xe/chuyến), **employee-service** (nhân sự/Dashboard)
và **booking-service** (đơn vé/nguồn thống kê), **AuthService** (đăng nhập mật khẩu/Google,
JWT và phân quyền). Xem [BE/README.md](BE/README.md) để chạy
Compose chung và kiểm thử tích hợp PostgreSQL. Kết quả B1–B6 và hợp đồng ghép FE nằm tại
[BE/docs/acceptance.md](BE/docs/acceptance.md) và [BE/docs/fe-handoff.md](BE/docs/fe-handoff.md).
Lệnh npm ở gốc chạy `FE/`; `FE/frontend/` là bản thứ hai cần đối chiếu khi ghép.

FE hiện dùng Prisma/MySQL. Việc chuyển sang Spring phải ghép cả route API và trang
server theo tài liệu bàn giao, đồng thời đối chiếu ID, vé và giữ ghế.
