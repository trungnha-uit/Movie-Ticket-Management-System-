# Movie Ticket Management System

Ứng dụng web đặt vé phim: React/TypeScript, Spring Boot/Java 21, PostgreSQL trên Supabase và TestCafe.

[Ứng dụng](https://movie-ticket-management-system-azure.vercel.app/) · [Backend health](https://movie-ticket-backend-mclp.onrender.com/api/v1/health)

Schema đã triển khai theo SRS/D01–D10; các luồng API/UI, thanh toán và vận hành vẫn cần tích hợp đầy đủ. Xem [kế hoạch hiện tại](docs/planning/srs-alignment-plan.md).

## Chạy với PostgreSQL local

Cần Docker Desktop và Node.js/npm. Bước `npm install` dùng JDK 21 để chuẩn bị
dependency Maven. Từ thư mục gốc, chạy PowerShell:

```powershell
npm.cmd install
npm.cmd run dev:backend
```

`dev:backend` build Docker image, khởi động PostgreSQL và backend ở chế độ nền,
rồi chờ API tại `http://127.0.0.1:8080/api/v1/health` sẵn sàng. PostgreSQL nạp
schema và seed khi tạo volume mới. Lệnh `npm.cmd run db:build` chỉ khởi động PostgreSQL.

Terminal frontend, từ thư mục gốc:

```powershell
npm.cmd run dev:frontend:local
```

### Tài khoản dev local

Đăng nhập tại `http://localhost:5173/login`. Cả ba tài khoản mẫu dùng mật khẩu
`MovieDev2026!`.

| Vai trò | Email |
| --- | --- |
| Admin | `admin@movie-ticket.test` |
| Cinema Staff (Dev Cinema Sài Gòn) | `staff@movie-ticket.test` |
| Customer | `customer@movie-ticket.test` |

### Biến môi trường local

Để đăng nhập bằng tài khoản mẫu và thử các chức năng dùng PostgreSQL local,
có thể chạy ngay với cấu hình sẵn. Để thử Resend hoặc SePay Test Mode, dùng
[`.env.example`](.env.example) làm mẫu cho `.env`. Xem [hướng dẫn biến môi trường và bổ sung suất chiếu](docs/setup/local-development.md).

### Tạo suất chiếu demo và vé check-in

Sau khi backend Docker chạy và đã cấu hình `TICKET_QR_KEYS` cùng
`TICKETS_QR_ACTIVE_VERSION`, chạy:

```powershell
npm.cmd run dev:demo-data
npm.cmd run dev:demo-data -- --days 3
```

Mặc định script tạo một suất chiếu và sơ đồ ghế cho mỗi phim đang hoạt động
trong 5 ngày, tính từ ngày mai theo giờ Việt Nam. Có thể truyền thêm
`--from YYYY-MM-DD` để chọn ngày bắt đầu và `--days` để chọn từ 1 đến 14 ngày.
Script chỉ tạo lịch và ghế cho các suất tương lai. Script chuẩn bị một vé cho suất
check-in ngay, in đường dẫn cho Staff và dùng lại vé đó nếu còn lượt trong khung
check-in. Mở **My Tickets** bằng tài khoản Customer mẫu để lấy QR.

### Chạy webhook SePay Sandbox

Cài SePay CLI bằng `npm.cmd install -g sepay-cli`, đăng nhập bằng `sepay login`,
bật Test Mode, rồi cấu hình API Key của webhook
trùng với `PAYMENT_SEPAY_WEBHOOK_SECRET` trên backend local. Chạy listener ở
một terminal. Lệnh sẽ chuyển tiếp webhook đến `POST /api/v1/payments/webhooks/sepay`.

```powershell
npm.cmd run sepay:webhook
```

Điền `BANK_ACOUNT_ID` một lần trong `.env` bằng XID của tài khoản Sandbox.
Script cũng đọc `BANK_ACCOUNT_ID` nếu cấu hình đang dùng tên này. Ở terminal
khác, chạy lệnh dưới đây rồi nhập số tiền và mã `MT...` từ checkout cho từng
giao dịch. Nhấn Enter ở ô số tiền hoặc nhập `q` để thoát.

```powershell
npm.cmd run sepay:simulate
```

[Cấu hình SePay Sandbox và biến môi trường local](docs/setup/local-development.md#resend-và-sepay-test-mode)

## Chạy dev với PostgreSQL đã cấu hình

Cần Node.js/npm, JDK 21 và database theo [hướng dẫn DB](docs/database/README.md). Chạy PowerShell từ thư mục gốc:

```powershell
npm.cmd install
if (!(Test-Path .env)) { Copy-Item .env.example .env }
```

Điền kết nối PostgreSQL và cấu hình email trong `.env` theo [.env.example](.env.example). Giữ secret ở backend; không commit `.env`. Backend không tự chạy migration.

Terminal backend:

```powershell
cd backend
$env:SPRING_PROFILES_ACTIVE = 'dev'
.\mvnw.cmd spring-boot:run
```

Terminal frontend, từ thư mục gốc:

```powershell
npm.cmd run dev:frontend
```

Frontend: `http://localhost:5173`; backend: `http://localhost:8080`. Google OAuth, email và Docker xem tại [Identity setup](docs/design/identity.md).

## Kiểm tra

```powershell
npm.cmd run lint:frontend
npm.cmd run build:frontend
npm.cmd run test:e2e:browser
npm.cmd run test:e2e:pages
npm.cmd run test:e2e:identity
```

`test:e2e:browser` kiểm tra trình duyệt cho TestCafe. `test:e2e:pages` chạy các
bộ kiểm thử giao diện. `test:e2e:identity` kiểm thử luồng tài khoản và cần môi
trường test riêng. Kết quả chạy nằm trong `artifacts/`.
[Cách chuẩn bị và chạy test](docs/setup/running-tests.md) · [Kiểm chứng DB](docs/database/README.md#verification)

## Tài liệu và mã nguồn

- [Mục lục tài liệu và danh sách có thể bỏ](docs/README.md).
- [AGENTS.md](AGENTS.md): quy tắc làm việc; [CONTEXT.md](CONTEXT.md): thuật ngữ; [kiến trúc](docs/design/software-structure.md).
- `frontend/`: giao diện; `backend/`: API và migrations; `tests/`: test cases, TestCafe và fixtures; `scripts/`: tiện ích phát triển.
