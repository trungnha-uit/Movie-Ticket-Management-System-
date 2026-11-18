# Project spec — Online Movie Ticket Booking

Ngày tổng hợp: 18/11/2026. Đây là bản tóm tắt mục tiêu triển khai, không phải bằng chứng toàn bộ chức năng đã hoàn thành và không thay thế SRS/ADR.

## 1. Baseline và phạm vi

Nguồn: [SRS 2.0](../reports/Software_Requirements_Specification.docx), [Use Case 2.0](../reports/Use_Case.docx), [AGENTS](../../AGENTS.md), [CONTEXT](../../CONTEXT.md), [business rules](business-rules.md), [kiến trúc](../design/software-structure.md), [ADRs](../adr/) và [kế hoạch đồng bộ](../planning/srs-alignment-plan.md). Khi có khác biệt, áp dụng thứ tự ưu tiên trong AGENTS; các quyết định D01–D10 đã duyệt được giữ nguyên.

Sản phẩm là web application cho mua vé online, bán tại quầy, thanh toán qua provider, phát vé/QR, check-in nhóm, hoàn tiền có Admin duyệt và báo cáo BM22/BM23. Không mở rộng thành ứng dụng Android, quản lý kho, tính lương hay hệ thống kế toán đầy đủ. TestCafe là công cụ kiểm thử.

Phương thức đăng ký/đăng nhập trong phạm vi: email/mật khẩu và Google được cấu hình, theo quyết định chủ dự án ngày 18/11/2026.

## 2. Actors và quyền

| Actor | Phạm vi |
|---|---|
| Khách chưa đăng nhập | Xem/tìm phim, chi tiết, rạp và suất công khai; đăng ký/đăng nhập. Không mua online bằng danh tính giả. |
| Customer ACTIVE, email đã xác minh | Mua online, xem vé của mình, sửa tên/điện thoại được phép, đổi email có xác minh, khôi phục mật khẩu và gửi yêu cầu hoàn đủ điều kiện. |
| Admin được cấp tài khoản | Quản lý tài khoản theo quyền, phim/venue/suất, gán Staff một Cinema, sửa cấu hình, duyệt yêu cầu hoàn Customer, nhập nguồn báo cáo và chốt/xuất báo cáo. Không tùy ý hủy Booking đã xác nhận. |
| Cinema Staff được cấp tài khoản | Check-in theo quyền; bán tại quầy, xác nhận tiền mặt, đọc/in/in lại vé tại Cinema được phân công. Không có quyền Admin hoặc tự sửa profile/Forgot password. |
| Payment Provider | Xử lý tiền bên ngoài; cung cấp bằng chứng thu/hoàn/hủy để backend kiểm chứng. |
| Người vận hành được chủ dự án chỉ định | Backup/restore và lấy lại dữ liệu lưu dài hạn; quyền Admin ứng dụng không tự cấp quyền hạ tầng. |

Backend kiểm tra authentication, role, ownership, trạng thái tài khoản và phạm vi Cinema; ẩn nút hoặc route guard không thay thế kiểm tra này. `SUSPENSE` chặn đăng nhập và phiên hiện hành ở request tiếp theo.

## 3. Kiến trúc và dữ liệu

Một React/TypeScript frontend gọi REST/JSON đến một Spring Boot/Java 21 modular monolith, lưu PostgreSQL trên Supabase. Spring Boot sở hữu Identity; frontend không truy cập trực tiếp bảng nghiệp vụ và không giữ secret.

| Module | Trách nhiệm và dữ liệu sở hữu |
|---|---|
| Identity | Account, session, role/status, email challenge, reset token, provider identity và phân công Staff. |
| Catalog | Movie, metadata/poster, tìm kiếm và archive. |
| Venue | Location → Cinema → Hall, mẫu layout/Seat và cửa sổ check-in riêng từng Cinema. |
| Scheduling | Showtime, giá suất, lịch phòng, buffer đã chốt. |
| Booking | Buyer/channel, ownership, ghế mua và giá lịch sử, giữ ghế/deadline; phối hợp quy trình qua contract. |
| Payment | Attempt, quote, kết quả đã kiểm chứng, receipt, provider operation, đối soát và ngân sách hoàn. |
| Tickets | Một Ticket/QR cho Booking, quyền vào hiện hành, vé sắp tới và lịch sử. |
| Ticket Validation | Xem trước/confirm nhóm vào, kiểm tra suất/thời gian và audit check-in. |

Mỗi module có `api/application/domain/infrastructure`; module khác chỉ gọi application contract, không gọi repository trực tiếp. Settings/reporting/refund orchestration cần hoàn thiện contract/ownership G0 theo kiến trúc; không tạo module mới hoặc đưa nghiệp vụ vào `shared` chỉ từ bản tổng hợp này.

DB đã được nâng cấp V3–V5 ngày 17/11/2026, có 42 bảng ứng dụng theo [biên bản triển khai](../database/supabase-deployment-2026-11-17.md). Đây là phần persistence, không chứng minh API/UI/provider đã tích hợp. Giữ nguyên migrations đã áp dụng; `current_db.sql` là target sinh cho DB rỗng, không chạy lại lên DB live. Quy trình tại [database guide](../database/README.md).

## 4. Yêu cầu chức năng và nghiệm thu

Mỗi dòng dưới phải được triển khai cùng validation, authorization, API/UI, kiểm tra DB và traceability. Mapping BM/QD/UC chi tiết nằm trong [ma trận SRS](../planning/srs-alignment-plan.md#4-ma-trận-toàn-bộ-yêu-cầu-chức-năng-srs).

| SRS | Yêu cầu đích / điều kiện nghiệm thu chính | Gói |
|---|---|---|
| ID-01 | Đăng ký Customer; code email 6 số có xác minh server, hết hạn/resend; Google OIDC đã kiểm chứng `email_verified=true` được miễn code đăng ký. | G2 |
| ID-02 | Login/logout/session; Google theo provider+subject. Không tự ghép account theo email; liên kết cần Customer đã đăng nhập chủ động thực hiện. | G2 |
| ID-03 | Forgot password chỉ ACTIVE Customer với email hiện hành đã xác minh; token một lần/30 phút, đổi thành công vô hiệu phiên cũ. Google Customer có thể tạo mật khẩu đầu tiên cùng ID. | G2 |
| ID-04 | Bảo vệ endpoint theo role/ownership/Staff-Cinema; public registration không tạo Admin/Staff; giữ CSRF cho các mutation dùng session. | G2–G9 |
| ID-05 | Chỉ Customer sửa profile cho phép; email mới chỉ thay email cũ sau xác minh. Giữ ID, role, provider links và lịch sử; Admin/Staff bị chặn cả UI/backend. | G2 |
| ID-06 | Admin tạo/sửa/archive phim; không archive khi có suất tương lai, không mất tham chiếu vé cũ. | G3 |
| ID-07 | Active catalog/search/filter/details từ backend thật; phim tại Location suy ra từ Showtime, không có cờ nguồn độc lập. | G3 |
| ID-08 | Quản lý đúng hierarchy venue và hai offset check-in không âm riêng từng Cinema; không tự đặt cửa sổ chung. | G3 |
| ID-09 | Gán mẫu layout cho Hall; bất biến sau lần dùng Showtime đầu tiên, kể cả sau khi xóa suất. | G3 |
| ID-10 | Admin quản lý suất; chống overlap cùng Hall bằng buffer của suất trước đã chốt. Kiểm tra confirmed Booking/hold còn hạn/payment pending và race trước sửa/xóa theo QD27. | G1/G4 |
| ID-11 | Tra cứu suất/availability thật; toàn BOOKED là Sold Out, HELD chỉ tạm không khả dụng. | G4/G5 |
| ID-12 | Seat map đúng Hall; server enforce max_seats, UI vẫn bỏ chọn được ở mức tối đa. | G5 |
| ID-13 | Confirm ghế tạo hold tất cả hoặc không ghế nào; deadline từ server. Refresh/retry không gia hạn; worker hết hạn không phụ thuộc browser close. | G5 |
| ID-14 | Hai người tranh cùng ghế chỉ một bên giữ thành công; bên thua nhận conflict và chọn lại; kiểm tra trạng thái DB cuối. | G5 |
| ID-15 | Một Booking có nhiều Attempt, chỉ một ACTIVE; Pay lặp không tạo attempt/charge trùng; retry khi hold còn hạn, quote bất biến. | G6 |
| ID-16 | Xác thực callback/query, đúng reference/amount/currency/environment; xử lý SUCCESS/FAILED/CANCELLED/PENDING/UNKNOWN/timeout/late SUCCESS đúng quy tắc. | G6 |
| ID-17 | Thanh toán hợp lệ → Booking CONFIRMED, ghế BOOKED, đúng một Ticket/QR nhất quán; cash dùng receipt Staff đúng quyền. | G6–G8 |
| ID-18 | Customer chỉ xem vé của mình; upcoming/open-window luôn hiện; lịch sử đến Showtime.start + 720 giờ, gồm biên, không xóa dữ liệu. | G7 |
| ID-19 | Staff confirm số người thực vào, không vượt E=N−A−R−B; atomic/idempotent, cùng QR dùng cho nhóm sau, cửa sổ rạp gồm hai biên. | G7/G9 |
| ID-20 | Bán tại quầy không account Customer trong cửa sổ check-in của suất PUBLISHED; chỉ nhóm hiện diện, cash/transfer hợp lệ; in/in lại và check-in là thao tác riêng. | G8 |
| ID-21 | Customer xin hoàn toàn phần/một phần Booking đã trả tiền và đủ điều kiện, Admin duyệt/từ chối; hoàn đã xác minh mới thu hồi quyền và trả ghế. | G9 |
| ID-22 | Admin cập nhật bốn thông số nguyên dương có phiên bản/snapshot/audit; không áp ngược chính sách mới lên bản ghi cũ. | G1 |
| ID-23 | BM22/BM23 đúng nguồn, kỳ, VND và bộ lọc; dữ liệu thiếu khác 0; chốt bất biến, xuất Excel cùng snapshot/filter với UI. | G10 |

## 5. Quy tắc nhất quán liên module

### Cấu hình và lịch

Khởi tạo `max_seats=10`, `m_seat_holds=10`, `m_movie_gap=15`, `m_refund=180`. Duration tính phút nguyên; chưa có trần nghiệp vụ. DB hiện dùng miền int32 dương; API/UI phải thống nhất giới hạn biểu diễn kỹ thuật và kiểm tra overflow thời gian, không clamp/làm tròn/ghi một phần.

Booking chốt limit/hold/refund và version tại hold thành công. Showtime chốt buffer khi tạo. Đổi global, reload, retry hoặc sửa suất không thay snapshot cũ. Booking cũ thiếu refund snapshot nhận chuyển tiếp 180 phút một lần có provenance; không ghi đè snapshot thật. Cửa sổ check-in Cinema độc lập với bốn cấu hình này. Xem ADR 0008/0016.

### Hold, thanh toán và Ticket

Seat chỉ có `AVAILABLE → HELD → BOOKED`; expiry/kết thúc tường minh/payment cancellation hợp lệ có thể trả HELD về AVAILABLE. FAILED giữ đến deadline gốc. UNKNOWN phải đối soát, không tự coi FAILED. PENDING đến timeout cần query/cancel theo capability rồi xử lý bằng chứng tiền thực tế.

Late SUCCESS chỉ xác nhận khi đáp ứng toàn bộ quy tắc ở business rules §14, gồm không chiếm ghế của người khác; không đáp ứng thì Payment giải quyết reversal riêng. Không hoàn một khoản chưa từng thu thành công. Confirmation, Seat và Ticket phải commit nhất quán; callback/Pay/retry không sinh thêm vé.

Chỉ tính tổng giá ghế Showtime đã chốt ở backend. Không thu demo extras hoặc phí 10.000đ. Giữ giá VND gốc và quote ngoại tệ riêng từng Attempt. Form browser không thu/lưu PAN/CVV thật; tích hợp UI thanh toán theo contract provider được kiểm chứng.

### Refund và admission

Yêu cầu mới phải thuộc Customer, đủ tiền/ghế được hoàn, chưa có lượt vào và `server_now < Showtime.start − captured_m_refund`. Đúng cutoff từ chối. Request hợp lệ trước lượt vào/hạn tiếp tục được xử lý; phần không block vẫn được vào.

Tạo request phải reserve ngân sách và block đúng quyền một cách nguyên tử. Admin approval chưa chứng minh hoàn tiền. Chỉ khi có approval và verified provider success mới commit hoàn/accounting, thu hồi đúng quyền và trả đúng ghế; giữ lịch sử mua.

Lỗi/UNKNOWN giữ BOOKED, block và reserved budget; đối soát cùng operation, không gửi lệnh hoàn mới gây trùng. Chỉ gỡ block/budget khi có kết luận an toàn rằng chưa hoàn và không còn lệnh có thể thành công; ghế vẫn BOOKED của người mua. Refund tiền mặt/tại quầy chưa được quyết định trong phạm vi Customer refund.

`E=N−A−R−B`: N mua ban đầu, A thực vào, R hoàn thành công, B đang block. Không đếm trùng B/R, không sửa A để giả việc sử dụng vé. E=0 chỉ vì block không thành USED/khóa QR vĩnh viễn; full refund không tạo lượt vào. Check-in, first-entry/refund race và completion phải bảo toàn quyền không âm.

### Báo cáo

- BM22: thu/hoàn đã kiểm chứng theo ngày giao dịch provider; cash theo server xác nhận thu. Net = thu − hoàn hoàn tất; kỳ chỉ hoàn có thể âm.
- BM23: A = thu vé − hoàn thành công theo tháng Showtime; B thuần và D/E/G1–G4 theo kỳ phát sinh từ chứng từ ngoài. `C=A+B; F=C−D−E; G=G1+G2+G3+G4; I=F−G`. Input chi phí không âm; thiếu input không mặc định 0.
- Giờ báo cáo `Asia/Ho_Chi_Minh`, tiền VND gốc, loại Sandbox/fake/demo. Popular Movies đếm số người từ check-in ACCEPTED theo thời điểm vào, không đếm ghế bán hay lượt in.
- Chỉ Admin chốt tháng đã kết thúc, đủ dữ liệu, không còn thu/hoàn/reversal liên quan chưa rõ; lưu nguồn/cutoff/filter/version/actor/time bất biến. Late evidence về kỳ gốc còn mở; kỳ đã đóng thì điều chỉnh một lần vào ngày đầu kỳ mở tiếp theo, giữ riêng ngày provider và ngày ghi server.

## 6. Contract và giao diện cần hoàn thiện

Contract REST dưới `/api/v1/` cần mô tả request/response, role/ownership/Cinema, CSRF, pagination, lỗi, request/idempotency ID, thời gian server, phiên bản và side effect. Endpoint mới chưa có phải ghi là thiết kế, không coi đường dẫn đề xuất là API đã hoạt động. Identity hiện dùng session; không tự thay bằng JWT.

| Luồng | Contract liên module tối thiểu |
|---|---|
| Tạo/sửa suất | Catalog eligibility, Venue Hall/layout, settings snapshot; kiểm tra Booking/Payment trước mutation. |
| Giữ ghế | Principal từ Identity, Showtime/giá từ Scheduling, layout từ Venue; Booking trả ID/deadline/giá/config version. |
| Thanh toán | Payment đọc purchase/hold qua Booking; persist operation và kiểm chứng provider; phối hợp Booking/Tickets để confirm nhất quán. |
| Counter | Identity phân công hiện hành; Booking buyer/channel; Payment receipt hoặc bank verification; Tickets print data; Validation confirm riêng. |
| Hoàn/check-in | Booking ownership/ghế, Payment money/budget, Tickets quyền E, Validation actual admissions; serialize eligibility/block/completion. |
| Báo cáo/archive | Composition qua public source contracts, không đọc repository module khác; preserve nguồn và historical IDs. |

Giữ routes công khai/Customer hiện có. Workspace dùng `/admin` với `/dashboard`, `/users`, `/bookings`, `/movies`; bổ sung `/admin/showtimes`, `/admin/settings`. Staff dùng `/staff`, `/staff/bookings`, `/staff/checkin`, `/staff/create-booking`. Route mới là mục tiêu chưa triển khai; không tạo alias gốc như `/users`.

## 7. NFR và vận hành

| Yêu cầu | Bằng chứng cần có |
|---|---|
| Bảo mật | HTTPS, BCrypt, secret server-side, xác minh provider, CSRF/session/role; không log password/token/QR/PAN/CVV. |
| Cạnh tranh/idempotency | Test đa kết nối trên DB cô lập cho hold/check-in/refund/cash/callback, kiểm tra final state và không trùng hiệu ứng. |
| Hiệu năng | Availability p95 ≤2 giây; ít nhất 50 Customer sessions độc lập đồng thời, kèm dataset/cấu hình/latency/errors và consistency sau tải. |
| Backup | Backup đầy đủ ít nhất tuần, RPO ≤7 ngày/RTO ≤24 giờ; giữ 8 bản tuần/12 bản tháng đã kiểm chứng; có diễn tập phục hồi riêng. |
| Lưu dài hạn | Cả hoạt động cuối và truy xuất chi tiết/export có chủ đích cuối đều quá một năm lịch; loại tương lai/active/unresolved. Gói mã hóa ngoài DB, index tra cứu; chỉ gỡ chi tiết sau xác minh và phục hồi thử thành công. Không tự xóa kho dài hạn. |
| Lấy lại dữ liệu | Admin yêu cầu, người vận hành cung cấp read-only ≤24 giờ; không tái phát hành vé/quyền vào hoặc sửa báo cáo đóng. Reconcile provider sau cutoff trước mở lại mutation liên quan. |

## 8. Hiện trạng, điểm mở và Definition of Done

Theo đối chiếu code/tài liệu hiện tại: có nền Identity, Admin Movie/account/Booking/dashboard và reader My Tickets; catalog/hold/checkout còn dùng demo, Staff/refund/reporting đầy đủ còn cần tích hợp. 42 bảng và 53 kiểm tra SQL cô lập đã được ghi nhận trước đó, không thay cho nghiệm thu toàn luồng. Phiên viết spec này không chạy lại ứng dụng, provider hoặc DB live.

Các phần cần thiết kế tiếp: ownership/application contracts settings và reporting; OpenAPI endpoint mới; cơ chế worker/recovery; capability cancel/query/refund và bằng chứng của từng provider; CARD trong filter BM22/ngày mở rạp; công cụ Excel, scan QR, load test và kho backup/archive. Không biến các điểm này thành quyết định đã duyệt.

Một gói chỉ Done khi có requirement → AC → contract → code/API/UI → test → kết quả thực thi; có migration/upgrade nếu cần, chạy trên môi trường cô lập, giữ lịch sử và các invariant. TestCafe mock UI không chứng minh provider/DB integration; PGlite không chứng minh native multi-connection races; RPO/RTO phải có diễn tập. Thứ tự G0–G11 và thư viện/dịch vụ xem [dependencies](../setup/dependencies.md); kết quả lưu tại [traceability](../../tests/traceability/README.md).
