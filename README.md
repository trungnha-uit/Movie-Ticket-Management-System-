# Movie Ticket Management System

Ứng dụng web đặt vé phim: React/TypeScript, Spring Boot/Java 21, PostgreSQL trên Supabase và TestCafe.

[Ứng dụng](https://movie-ticket-management-system-azure.vercel.app/) · [Backend health](https://movie-ticket-backend-mclp.onrender.com/api/v1/health)

Schema đã triển khai theo SRS/D01–D10; các luồng API/UI, thanh toán và vận hành vẫn cần tích hợp đầy đủ. Xem [kế hoạch hiện tại](docs/planning/srs-alignment-plan.md).

## Chạy với PostgreSQL local

Cần Docker Desktop, Node.js/npm và JDK 21. Từ thư mục gốc, chạy PowerShell:

```powershell
npm.cmd install
npm.cmd run db:build
```

`db:build` nạp schema và seed vào volume mới. Các lần chạy sau dùng lại volume.

Terminal backend, từ thư mục gốc:

```powershell
npm.cmd run dev:backend
```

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
```

Identity E2E và SQL cần môi trường test riêng: [hướng dẫn test](docs/setup/running-tests.md), [kiểm chứng DB](docs/database/README.md#verification). Kết quả chạy nằm trong `artifacts/`, không commit.

## Tài liệu và mã nguồn

- [Mục lục tài liệu và danh sách có thể bỏ](docs/README.md).
- [AGENTS.md](AGENTS.md): quy tắc làm việc; [CONTEXT.md](CONTEXT.md): thuật ngữ; [kiến trúc](docs/design/software-structure.md).
- `frontend/`: giao diện; `backend/`: API và migrations; `tests/`: test cases, TestCafe và fixtures; `scripts/`: tiện ích phát triển.
