# j2ee-booking

Dự án đặt vé xe, tách riêng frontend và backend.

```text
j2ee-booking/
├── FE/frontend/         # Frontend Next.js, Prisma và MySQL
│   ├── app/             # Trang khách, trang quản trị và API
│   └── prisma/          # Schema và migration MySQL
├── BE/                  # Backend độc lập
│   ├── booking-service/ # Spring Boot quản lý đơn vé
│   └── TripService/     # Spring Boot quản lý xe và chuyến đi
│       ├── src/main/    # Mã nguồn và cấu hình PostgreSQL
│       ├── src/test/    # Kiểm thử tích hợp API
│       └── README.md    # Hướng dẫn chạy và tài liệu API
└── package.json         # Lệnh tiện ích chạy FE từ thư mục gốc
```

## Frontend

Cài Node.js và npm tương thích với Next.js 16. Cấu hình MySQL, cookie phiên và migration theo [hướng dẫn frontend](FE/frontend/README.md). Chạy từ thư mục gốc:

```sh
npm run install:fe
npm run dev
```

Mở http://localhost:3000. Các lệnh khác: `npm run lint`, `npm run build`,
`npm run start` (sau khi build).

Có thể chạy trực tiếp các lệnh npm từ `FE/frontend/`.

## Backend

- [Trip Service](BE/TripService/README.md) quản lý xe và chuyến đi bằng PostgreSQL.
- [Booking Service](BE/booking-service/README.md) quản lý đơn vé bằng PostgreSQL và nhận JWT từ dịch vụ xác thực.
