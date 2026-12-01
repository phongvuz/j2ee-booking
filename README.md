# j2ee-booking

Dự án đặt vé xe khách.

| Thư mục | Phạm vi |
| --- | --- |
| [FE/frontend](FE/frontend/README.md) | Giao diện Next.js kết nối bốn dịch vụ Spring Boot |
| [BE/AuthService](BE/AuthService/README.md) | Đăng nhập mật khẩu/Google, JWT và phân quyền |
| [BE/EurekaServer](BE/EurekaServer/README.md) | Registry đăng ký và tìm service, cổng 8761 |
| [BE/TripService](BE/TripService/README.md) | Chuyến, xe, điều phối và giữ ghế |
| [BE/booking-service](BE/booking-service/README.md) | Đơn vé, thanh toán, hoàn tiền và email |
| [BE/employee-service](BE/employee-service/README.md) | Nhân viên và Dashboard |
| [BE](BE/README.md) | Compose, PostgreSQL và test tích hợp |

Chạy giao diện từ gốc repo bằng `npm run install:fe` và `npm run dev`.
