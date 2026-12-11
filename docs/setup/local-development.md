# Phát triển với PostgreSQL local

Chạy `npm run dev:backend` từ thư mục gốc theo [README](../../README.md#chạy-với-postgresql-local).
Docker Compose build image, chờ PostgreSQL sẵn sàng rồi chạy Spring Boot với
profile `local` và mở API tại `http://127.0.0.1:8080`. Backend trong Docker kết
nối tới `postgres:5432/movie_ticket_dev`. PostgreSQL 17
khởi tạo volume mới bằng schema V1–V20 và [seed](../../scripts/dev-db/seed.sql).
Seed có ba tài khoản, một phân công Staff, bốn phim, hai rạp và suất chiếu còn
sắp tới trong năm ngày theo giờ Việt Nam. Mỗi suất có 32 ghế. Các tài khoản
đã hoạt động nên có thể đăng nhập ngay. Các giao dịch bắt đầu khi thực hiện
luồng đặt vé trong ứng dụng.

```powershell
docker compose -f compose.dev-db.yaml logs -f backend
docker compose -f compose.dev-db.yaml stop backend postgres
```

## Bổ sung suất chiếu

Chạy từ thư mục gốc khi cần bổ sung lịch cho năm ngày tiếp theo:

```powershell
docker compose -f compose.dev-db.yaml exec -T postgres psql -X -v ON_ERROR_STOP=1 -U movie_ticket_dev -d movie_ticket_dev -f /docker-entrypoint-initdb.d/20-seed.sql
```

Seed bỏ qua suất đã có ở cùng phòng và giờ, kể cả suất từng bị gỡ, và bỏ qua
khung giờ bị chồng lịch. `docker compose -f compose.dev-db.yaml stop` dừng DB
và giữ volume. Volume chỉ tự nạp schema vào lần khởi tạo đầu tiên. Khi schema
đổi, áp dụng migration tiếp theo cho DB đã có dữ liệu hoặc tạo volume mới.
[Hướng dẫn khởi tạo PostgreSQL của Docker](https://docs.docker.com/guides/postgresql/immediate-setup-and-data-persistence/)

Với volume local đã có V17, áp các migration còn thiếu theo thứ tự V18, V19, V20 trước khi build backend mới.

```powershell
Get-Content backend/src/main/resources/db/migration/V18__online_checkout_concessions.sql -Raw | docker compose -f compose.dev-db.yaml exec -T postgres psql -X -v ON_ERROR_STOP=1 -U movie_ticket_dev -d movie_ticket_dev
Get-Content backend/src/main/resources/db/migration/V19__concession_refund_provider_quote.sql -Raw | docker compose -f compose.dev-db.yaml exec -T postgres psql -X -v ON_ERROR_STOP=1 -U movie_ticket_dev -d movie_ticket_dev
Get-Content backend/src/main/resources/db/migration/V20__manual_customer_refunds.sql -Raw | docker compose -f compose.dev-db.yaml exec -T postgres psql -X -v ON_ERROR_STOP=1 -U movie_ticket_dev -d movie_ticket_dev
```

**Admin → Reports → Revenue** tính giao dịch Test/Sandbox đã xác minh
trên profile local.
Để nhập chi phí hoặc doanh thu đồ ăn ngoài hệ thống, mở **Record profit inputs**,
chọn rạp và ngày phát sinh trong tháng đã kết thúc. Form lưu chứng từ và mở
báo cáo tương ứng. Báo cáo thực cần
`REPORTING_FIRST_OPENING` và `REPORTING_OPENING_SOURCE`.

## Tạo suất chiếu demo và vé check-in

```powershell
npm run dev:demo-data
npm run dev:demo-data -- --from 2026-12-15 --days 3
```

Mặc định script tạo một suất có sơ đồ ghế cho mỗi phim đang hoạt động mỗi
ngày, bắt đầu từ ngày mai trong năm ngày theo giờ Việt Nam. Một suất riêng tại
rạp của tài khoản Staff seed có vé để check-in ngay. Script in đường dẫn đến
suất check-in này.
Mở My Tickets của `customer@movie-ticket.test` để lấy ảnh QR, rồi tải ảnh hoặc
nhập mã trong Staff Check-in. Chạy lại giữ các suất tương lai đã tạo và dùng lại
vé còn lượt trong khung check-in. Khi vé hết lượt hoặc hết khung, lần chạy sau
tạo một suất check-in mới để thử tiếp.
Script dùng PostgreSQL của Docker local và khóa QR đã cấu hình trên backend.

## Resend và SePay Test Mode

Backend `local` dùng cấu hình server-side trong `.env` ở thư mục gốc. Dùng các
biến sau khi cần chạy luồng tương ứng.

| Luồng | Cấu hình |
| --- | --- |
| Resend | `RESEND_API_KEY`, `IDENTITY_MAIL_FROM` của domain đã xác minh và hai template đã publish theo [hướng dẫn Identity](../design/identity.md) |
| SePay Test Mode | `PAYMENT_SEPAY_ENABLED=true`, `PAYMENT_SEPAY_ACCOUNT`, `PAYMENT_SEPAY_BANK` và `PAYMENT_SEPAY_TOKEN` của Test Mode |
| Webhook SePay CLI | `PAYMENT_SEPAY_WEBHOOK_SECRET` trùng với API Key của webhook Sandbox. CLI chuyển tiếp tới `POST /api/v1/payments/webhooks/sepay` trên backend local. |
| Phát hành vé sau khi xác nhận thanh toán | `TICKET_QR_KEYS` và `TICKETS_QR_ACTIVE_VERSION` theo [hợp đồng thanh toán](../design/g6-payments.md#successful-capture-and-ticket) |

Dùng địa chỉ email mình kiểm soát khi thử gửi Resend. Khi backend chỉ chạy trên
loopback, dùng thao tác kiểm tra trạng thái thanh toán trong checkout để gọi
đối soát SePay từ backend.

Cài `sepay-cli` nếu chưa có lệnh `sepay`, đăng nhập bằng `sepay login`, bật Test
Mode và tạo webhook **SePay CLI** chọn xác thực **API Key** cho tài khoản
Sandbox. Đặt `BANK_ACOUNT_ID` trong `.env` bằng XID tài khoản Sandbox. Script
cũng đọc tên `BANK_ACCOUNT_ID` đã dùng trước đó. Chạy listener và mở một terminal
khác để nhập liên tiếp số tiền và mã checkout đang chờ xác minh.

```powershell
npm run sepay:webhook
npm run sepay:simulate
```

Nhập mã `MT...` đầy đủ. Script truyền mã qua nội dung chuyển khoản để SePay
nhận diện theo cấu hình mã thanh toán. Nhấn Enter ở ô số tiền hoặc nhập `q` để thoát.

[Nhận webhook bằng SePay CLI](https://developer.sepay.vn/vi/agents/cli/webhook-listen) · [Mô phỏng chuyển khoản Sandbox](https://developer.sepay.vn/en/agents/cli/sandbox)

Lệnh `dev:frontend:local` chạy Vite ở mode `local-db`, ẩn đăng nhập, đăng ký và
liên kết Google. Profile Spring `local` chạy độc lập với profile `google`.
Khi cần bật lại Google trên DB local, điền cấu hình OAuth trong `.env` và đặt
`LOCAL_BACKEND_PROFILES=local,google` trước khi chạy `npm.cmd run dev:backend`.
Chạy frontend bằng `npm.cmd run dev:frontend` để hiện nút Google.
Ảnh seed dùng tài nguyên sẵn trong frontend và profile local tắt upload poster.
