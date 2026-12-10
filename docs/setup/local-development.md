# Phát triển với PostgreSQL local

Chạy `npm run db:build` để khởi động PostgreSQL và `npm run dev:backend` để chạy
Spring Boot với profile `local`. Chạy các lệnh từ thư mục gốc theo [README](../../README.md#chạy-với-postgresql-local).
Profile `local` có sẵn cấu hình kết nối `127.0.0.1:15434/movie_ticket_dev`. PostgreSQL 17
khởi tạo volume mới bằng schema V1–V17 và [seed](../../scripts/dev-db/seed.sql).
Seed có ba tài khoản, một phân công Staff, bốn phim, hai rạp và suất chiếu còn
sắp tới trong năm ngày theo giờ Việt Nam. Mỗi suất có 32 ghế. Các tài khoản
đã hoạt động nên có thể đăng nhập ngay. Các giao dịch bắt đầu khi thực hiện
luồng đặt vé trong ứng dụng.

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

## Resend và SePay Test Mode

Backend `local` dùng cấu hình server-side trong `.env` ở thư mục gốc. Dùng các
biến sau khi cần chạy luồng tương ứng.

| Luồng | Cấu hình |
| --- | --- |
| Resend | `RESEND_API_KEY`, `IDENTITY_MAIL_FROM` của domain đã xác minh và hai template đã publish theo [hướng dẫn Identity](../design/identity.md) |
| SePay Test Mode | `PAYMENT_SEPAY_ENABLED=true`, `PAYMENT_SEPAY_ACCOUNT`, `PAYMENT_SEPAY_BANK` và `PAYMENT_SEPAY_TOKEN` của Test Mode |
| Webhook SePay | `PAYMENT_SEPAY_WEBHOOK_SECRET` và URL HTTPS mà SePay truy cập được, trỏ tới `POST /api/v1/payments/webhooks/sepay` trên backend local |
| Phát hành vé sau khi xác nhận thanh toán | `TICKET_QR_KEYS` và `TICKETS_QR_ACTIVE_VERSION` theo [hợp đồng thanh toán](../design/g6-payments.md#successful-capture-and-ticket) |

Dùng địa chỉ email mình kiểm soát khi thử gửi Resend. Khi backend chỉ chạy trên
loopback, dùng thao tác kiểm tra trạng thái thanh toán trong checkout để gọi
đối soát SePay từ backend. Để thử webhook, cấu hình URL HTTPS riêng cho Test Mode.
[Tích hợp webhook SePay](https://developer.sepay.vn/vi/sepay-webhooks/tich-hop-webhook)

Lệnh `dev:frontend:local` chạy Vite ở mode `local-db`, ẩn đăng nhập, đăng ký và
liên kết Google. Profile Spring `local` chạy độc lập với profile `google`.
Khi cần bật lại Google trên DB local, chạy backend với `local,google`, điền
cấu hình OAuth trong `.env` và chạy frontend bằng `npm.cmd run dev:frontend`.
Ảnh seed dùng tài nguyên sẵn trong frontend và profile local tắt upload poster.
