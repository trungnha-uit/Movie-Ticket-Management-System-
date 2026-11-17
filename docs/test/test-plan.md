# Kế hoạch kiểm thử hệ thống đặt vé xem phim trực tuyến

Kiểm chứng triển khai live 17/11/2026: migration Supabase `20261117152331`, 42/42 bảng bật RLS; toàn bộ cột cũ của 22 bảng giữ đúng fingerprint, quyền client vào điểm khôi phục bị chặn, bốn view security_invoker và một hàm check-in đúng signature. Guard smoke từ chối cấu hình 0/phân số và actor Admin thiếu; reader history/admissions chạy được trên dataset Ticket rỗng. Diễn tập atomic có dữ liệu giả dùng function/hook giống live đã pass; [biên bản](../database/supabase-deployment-2026-11-17.md). Đây không phải 53 case chạy trên live, E2E/provider thật, native concurrency hay bằng chứng RPO/RTO.

Cập nhật thực thi DB 17/11/2026: [check-database-alignment.mjs](../../tests/test-data/check-database-alignment.mjs) đã pass 53 kiểm tra trên PostgreSQL PGlite cô lập, gồm V1→V5, nâng cấp V1+V2 có dữ liệu, legacy snapshot/reset revocation, 12 ghế, cash, full/partial refund, safe closure/replay, báo cáo và metadata retention/RLS. Evidence tại artifacts/schema-validation/results.json; [hướng dẫn](../database/README.md). Không chuyển các đặc tả CFG/REF/RAD/SRH/REP/BTR bên dưới thành Pass toàn bộ: chưa kiểm thử native concurrency, API/UI E2E, provider thật, backup/restore hoặc schema live.

Cập nhật baseline D10 ngày 17/11/2026: [ADR 0017](../adr/0017-backup-and-long-term-transaction-retention.md) chốt backup tuần, RPO ≤7 ngày/RTO ≤24 giờ, giữ 8 bản tuần/12 bản tháng, không backup ngày. Chỉ chuyển cụm giao dịch kết thúc khi cả hoạt động cuối và intentional access đều quá 1 năm lịch, loại active/tương lai/chưa kết luận. Gói mã hóa ngoài DB giữ vô thời hạn, index còn tra cứu; chỉ gỡ chi tiết sau verified restore và recheck cạnh tranh, giữ FK/master/snapshot. Admin yêu cầu người vận hành lấy read-only ≤24h. [BTR-01–20](../../tests/test-cases/backup-and-long-term-retention.md) bao gồm biên năm/access/race/package/restore/key/retention/role/provider replay/đo RPO-RTO; tất cả Not Run. [Runbook](../setup/backup-and-long-term-retention.md) là dự kiến G11; chưa tạo backup, chuyển/xóa dữ liệu hoặc chạy phục hồi.

Cập nhật baseline D09 ngày 17/11/2026: [ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md) chốt số nguyên dương, không trần nghiệp vụ, khởi tạo 10/10/15/180; m_refund snapshot lúc tạo hold, Booking cũ thiếu snapshot chuyển tiếp 180 phút có nguồn migration. Refund mới phải trước hạn nghiêm ngặt, request cũ tiếp tục. Lịch sử 30×24h từ Showtime.start inclusive; upcoming/open-window luôn hiện, không xóa. Route con /admin và /staff không alias gốc. [SRH-01–18](../../tests/test-cases/settings-refund-history-and-routes.md) bao gồm validation/overflow/version/race/cutoff/history/migration/routes, tất cả Not Run; chưa triển khai G1/G7/G8/G9.

Cập nhật baseline D08 ngày 17/11/2026: [ADR 0015](../adr/0015-reporting-recognition-and-closing.md) chốt BM22 theo ngày giao dịch provider đã xác minh (cash theo server xác nhận thu), BM23 vé theo tháng Showtime, B thuần/chi phí theo tháng phát sinh; giờ Việt Nam, VND gốc, loại dữ liệu thử. Phim xem nhiều theo actual ACCEPTED admissions, không theo ghế bán. Chỉ chốt tháng đã kết thúc, đủ dữ liệu, không còn khoản liên quan chưa rõ; snapshot bất biến. Late event về kỳ nguồn còn mở hoặc điều chỉnh một lần ở kỳ mở tiếp theo khi nguồn đã chốt. [REP-01–20](../../tests/test-cases/reporting-recognition-and-closing.md) bao gồm khác kỳ/cutoff/race/replay/nguồn tiền/attendance; tất cả Not Run, G10 chưa triển khai.

Cập nhật baseline D07 ngày 17/11/2026: [ADR 0014](../adr/0014-reporting-scope-and-price-sources.md) đưa BM22/BM23 vào phạm vi; Admin nhập doanh thu đồ ăn B từ chứng từ ngoài theo rạp/kỳ và chi phí thủ công, có nguồn/ngày/người ghi nhận. Missing không tự bằng zero và không chốt lợi nhuận thiếu input. Mua thật chỉ thu snapshot giá ghế, không service fee hoặc demo extras; hoàn theo ghế lịch sử, không tự tạo hoàn đồ ăn ngoài. [RPS-01–12](../../tests/test-cases/reporting-price-sources.md) là đặc tả, tất cả Not Run; G6/G8/G9/G10 chưa triển khai. Không thêm kho/tính lương/kế toán đầy đủ; D08 sau đó đã chốt tại ADR 0015 và baseline REP-01–20 ở trên.

Cập nhật baseline D06 ngày 17/11/2026: [ADR 0013](../adr/0013-refund-admission-eligibility-and-counts.md) chốt không nhận refund request mới sau first entry, request hợp lệ trước entry vẫn tiếp tục và phần không block được vào. E=N-A-R-B, A chỉ là người thực vào; pending-zero không USED/khóa vĩnh viễn, gỡ block an toàn khôi phục đúng quyền trong window không đổi. [RAD-01–16](../../tests/test-cases/refund-admission-rights.md) là đặc tả G7/G9, tất cả Not Run; SQL/reader/UI chưa thay đổi. Hồi quy first-entry race, retry, multiple blocks và trạng thái khi refund sau entry. D09 còn mở.

Cập nhật baseline D05 ngày 17/11/2026: [ADR 0012](../adr/0012-refund-completion-seat-release.md) chốt release chỉ sau approval + verified refund success, cùng transaction với ghi hoàn tất/accounting và thu hồi quyền tương ứng trên vé cũ. Lỗi/chưa rõ giữ BOOKED/block/budget; đóng thất bại an toàn gỡ riêng block/reservation, ghế vẫn BOOKED. Bổ sung [RSL-01–12](../../tests/test-cases/refund-seat-release.md), tất cả Not Run; kiểm tra replay sau bán lại, đối soát và DB failure recovery không hoàn trùng. G9 chưa triển khai; D06 sau đó chốt tại ADR 0013, D09 còn mở.

Cập nhật baseline D04 ngày 17/11/2026: [ADR 0011](../adr/0011-customer-profile-and-password-reset-roles.md) giới hạn tự sửa hồ sơ và Forgot password cho Customer, bỏ quyền sửa hồ sơ Admin/Staff và ngoại lệ Admin reset ngày 25/10. [IAR-01–12](../../tests/test-cases/identity-role-boundaries.md) là đặc tả G2, tất cả Not Run; code/test thực thi cũ chưa thay đổi. Bổ sung kiểm tra Admin/Staff không được cập nhật profile, không có edit UI, không nhận/dùng token reset kể cả token Admin đã cấp trước. Hồi quy Customer/Google first-password và bảo vệ phiên/token hiện có.

Cập nhật baseline D03 ngày 17/11/2026: [ADR 0010](../adr/0010-counter-bookings-cash-and-staff-cinema.md) cho bán tại quầy không cần tài khoản Customer, tiền mặt/chuyển khoản, mỗi Staff được Admin gán một Cinema. Chỉ tạo Counter Booking trong cửa sổ check-in riêng của rạp, gồm hai biên; in/in lại và xác nhận cả nhóm là các thao tác riêng. [CTR-01–16](../../tests/test-cases/counter-bookings.md) là đặc tả G8, tất cả Not Run và chưa có automation. Mô tả “bắt buộc Customer/provider/suất tương lai” trước đây vẫn áp cho luồng online, không loại ngoại lệ counter. D03 chưa quyết định refund tiền mặt/khách vãng lai.

Cập nhật baseline D02 ngày 16/11/2026: [ADR 0009](../adr/0009-customer-refund-approval.md) thay quy tắc cấm/hoãn hoàn vé đã mua bằng Customer gửi yêu cầu hoàn toàn bộ/một phần, Admin xét duyệt/từ chối; không cho Admin hủy tùy ý. Bổ sung [REF-01–12](../../tests/test-cases/customer-refunds.md) cho G9, tất cả Not Run và chưa có automation. Gửi/duyệt không đồng nghĩa hoàn tất; đối soát Payment-required reversal vẫn riêng. Các mô tả cấm hủy cũ trong kế hoạch chỉ còn áp dụng với thao tác hủy trực tiếp bỏ qua quy trình. D05/D06 sau đó đã chốt tại ADR 0012/0013; D09 policy còn mở, email hoàn/hủy vẫn deferred.

Cập nhật baseline D01 ngày 16/11/2026: [ADR 0008](../adr/0008-versioned-booking-scheduling-settings.md) thay giới hạn ghế/hold/buffer cố định bằng cấu hình toàn hệ thống, chốt trên Booking/Showtime lúc tạo. Các ví dụ 10 ghế/10 phút/15 phút trong kế hoạch này là fixture khởi tạo hoặc mô tả code cũ, không còn là giới hạn vĩnh viễn. Bổ sung [CFG-01–16](../../tests/test-cases/booking-scheduling-settings.md) vào phạm vi nghiệm thu G1 và hồi quy Booking/Scheduling/Payment/Tickets/Validation; tất cả CFG hiện Not Run, chưa có automation. Miền giá trị chi tiết và `m_refund` vẫn chờ D09.

| Thuộc tính        | Nội dung                                                     |
| ----------------- | ------------------------------------------------------------ |
| Mã tài liệu       | TP-MTMS-01                                                   |
| Phiên bản         | 1.0                                                          |
| Ngày lập          | 26/10/2026                                                   |
| Trạng thái        | Dự thảo để nhóm rà soát                                      |
| Sản phẩm          | Online Movie Ticket Booking Web Application                  |
| Phương pháp       | Black-box testing và White-box testing                       |
| Phạm vi phát hành | MVP; hồi quy ID-03 đã có triển khai; CAT-03 theo kế hoạch R2 |

## 1. Mục tiêu

Kiểm chứng ứng dụng web đáp ứng yêu cầu của Customer, Admin và Cinema Staff; ưu tiên ngăn đặt trùng ghế, xác nhận thanh toán sai, phát hành vé trùng và ghi nhận vượt số lượt vào. Black-box testing đánh giá hành vi quan sát được qua giao diện và API. White-box testing đánh giá cấu trúc xử lý bên trong, các nhánh quyết định, transaction, rollback và cơ chế đồng thời.

Đây là kế hoạch thực hiện kiểm thử, không phải báo cáo kết quả. Mỗi lần chạy phải gắn với phiên bản mã nguồn, cấu hình môi trường và bằng chứng riêng.

## 2. Tài liệu cơ sở và truy vết

| Tài liệu                                                                                    | Mục đích sử dụng                                                                         |
| ------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------- |
| [AGENTS.md](../../AGENTS.md)                                                                | Quy tắc nghiệp vụ, phân quyền, trạng thái, giới hạn và mục tiêu chất lượng               |
| [CONTEXT.md](../../CONTEXT.md)                                                              | Thuật ngữ chuẩn và trách nhiệm module                                                    |
| [Software structure](../design/software-structure.md)                                       | React + TypeScript, Spring Boot, PostgreSQL; ranh giới module và chiến lược test         |
| [Requirements và backlog](../requirements/online-movie-ticket-booking-project.md)           | Story ID-01–05, CAT-01–03, VEN-01–02, SCH-01, BKG-01–04, PAY-01–02, TCK-01–03; NFR-01–08 |
| [SRS tiếng Việt](../reports/Software-Requirements-Specification.docs)                       | Bản tổng hợp dự thảo và các vấn đề chưa chốt; đối chiếu lại quyết định mới hơn khi chạy  |
| [ADR](../adr/)                                                                              | Kiến trúc, một QR cho một Booking, provider, cửa sổ check-in, Google và lưu poster       |
| [Hoãn hủy Booking](../planning/admin-booking-cancellation-considerations.md)                | Giới hạn chức năng Admin Booking hiện tại                                                |
| [Test cases](../../tests/test-cases/) và [traceability](../../tests/traceability/README.md) | Đặc tả và ánh xạ kiểm thử đã có                                                          |
| [TestCafe suites](../../tests/e2e/testcafe/) và [hướng dẫn chạy](../setup/running-tests.md) | Script hiện có, môi trường và bằng chứng thực thi                                        |

Thứ tự ưu tiên: quyết định rõ ràng của chủ dự án → AGENTS.md → ADR được duyệt và kiến trúc được duyệt → CONTEXT.md → yêu cầu/kế hoạch. Các phương án schema hoặc quote còn ở trạng thái đề xuất không tự trở thành tiêu chí nghiệp vụ đã duyệt. Nếu phát hiện mâu thuẫn ảnh hưởng kết quả mong đợi, ghi vấn đề và dừng kết luận cho kịch bản đó để làm rõ.

Mã `BB-*` và `WB-*` dưới đây là nhóm kịch bản trong test plan. Khi tách test case chi tiết, giữ các mã case hiện có và ánh xạ theo chuỗi: **yêu cầu → acceptance criteria → test case → test tự động → kết quả chạy**. Một dòng có nhiều biến thể phải được tách để báo cáo kết quả từng biến thể.

## 3. Phạm vi kiểm thử

### 3.1. Các module

| Module            | Nội dung kiểm thử                                                                                              | Yêu cầu                                          |
| ----------------- | -------------------------------------------------------------------------------------------------------------- | ------------------------------------------------ |
| Identity          | Đăng ký/xác minh, Google, đăng nhập/đăng xuất, phân quyền, hồ sơ, đổi email, đặt lại mật khẩu, ACTIVE/SUSPENSE | ID-01–05 và quyết định chủ dự án trong AGENTS.md |
| Catalog           | Tạo/sửa Movie, validation, poster, danh mục/tìm kiếm/lọc/chi tiết, archival                                    | CAT-01–03                                        |
| Venue             | Quan hệ Location–Cinema–Hall, Seat Layout và cấu hình check-in riêng từng Cinema                               | VEN-01–02                                        |
| Scheduling        | Tạo/quản lý Showtime, xung đột, buffer 15 phút và điều kiện xóa                                                | SCH-01                                           |
| Booking           | Lọc Showtime, trạng thái ghế, tối đa 10 ghế, giữ ghế 10 phút và tranh chấp ghế                                 | BKG-01–04                                        |
| Payment           | Payment Attempt, retry, idempotency, xác thực callback, đối soát, quote và reversal                            | PAY-01–02                                        |
| Tickets           | Một Ticket/QR cho một Booking, nội dung vé, My Tickets, lịch sử và tính nhất quán                              | TCK-01–02                                        |
| Ticket Validation | QR, check-in từng nhóm, giới hạn lượt vào, request lặp/đồng thời, thời gian và audit                           | TCK-03                                           |

Luồng tích hợp chính: Identity/Catalog/Venue → Scheduling → Booking → Payment → Tickets → Ticket Validation. Kiểm thử tích hợp đi qua application contract; không tạo phụ thuộc trực tiếp giữa repository của các module.

### 3.2. Giới hạn phạm vi

- ID-03 và CAT-03 vẫn là R2 theo backlog. ID-03 đã có code nên thuộc hồi quy hiện tại; CAT-03 chạy đầy đủ khi chức năng sẵn sàng, đồng thời kiểm tra các ràng buộc bảo toàn lịch sử có thể kiểm chứng ngay.
- Đổi email có xác minh và Apple ID được lập kịch bản theo yêu cầu; chỉ chạy tích hợp khi có workflow/cấu hình tương ứng. Form hồ sơ hiện tại chỉ sửa tên/điện thoại, email chỉ đọc.
- Không kiểm thử như chức năng hiện có: hủy Booking bởi Admin và email hủy, Staff dashboard đang hoãn, khách tự hủy vé đã mua, PayPal thẻ LIVE, phân phòng động, xử lý tiền trực tiếp, nghiệp vụ concession/phụ phí/khuyến mãi hoàn chỉnh.
- Checkout demo và QR có payload demo chỉ chứng minh hành vi giao diện. Chúng không chứng minh đã tạo Seat Hold, Payment Attempt, giao dịch tiền thật hoặc Ticket.

## 4. Chiến lược và mức ưu tiên

| Mức | Áp dụng                                                                                                          |
| --- | ---------------------------------------------------------------------------------------------------------------- |
| P0  | Trùng ghế, sai thanh toán, callback giả, trùng vé, vượt lượt vào, lỗ hổng phân quyền hoặc truy cập vé người khác |
| P1  | Luồng chính, xác minh email, timeout/retry, lịch chiếu, bảo toàn lịch sử, trạng thái tài khoản                   |
| P2  | Trình bày, responsive, thông báo/lỗi phục hồi và trải nghiệm phụ trợ                                             |

Black-box/White-box là phương pháp thiết kế kiểm thử, không đồng nhất với mức kiểm thử. Một API test có thể là Black-box nếu chỉ dựa trên hợp đồng bên ngoài; một JUnit test chỉ được tính vào White-box khi kiểm chứng đường đi, nhánh hoặc cấu trúc xử lý đã xác định.

| Mức kiểm thử         | Công cụ                                       | Vai trò                                                               |
| -------------------- | --------------------------------------------- | --------------------------------------------------------------------- |
| Unit backend         | JUnit 5, Mockito                              | White-box các nhánh validation, trạng thái, điều kiện và lỗi adapter  |
| Integration backend  | Spring Boot Test, PostgreSQL test             | REST/security, transaction, persistence, rollback và tranh chấp thật  |
| Browser acceptance   | TestCafe                                      | Black-box luồng Customer/Admin/Staff, lỗi và phục hồi qua trình duyệt |
| Frontend chuyên biệt | Vitest + React Testing Library theo kiến trúc | Kế hoạch cho logic phức tạp; hiện chưa được cài đặt trong frontend    |
| Hiệu năng            | Bộ phát tải API, đề xuất k6 hoặc JMeter       | Đo NFR-04/05; bổ sung cấu hình/script trước khi chạy                  |
| Coverage             | Đề xuất JaCoCo cho Java                       | Báo cáo statement/branch coverage; cần cấu hình trước khi thu thập    |

## 5. Kế hoạch Black-box testing

### 5.1. Kỹ thuật thiết kế

| Kỹ thuật              | Dữ liệu và cách áp dụng                                                                                                    |
| --------------------- | -------------------------------------------------------------------------------------------------------------------------- |
| Phân vùng tương đương | Email hợp lệ/sai/trùng; role Customer/Admin/Staff/anonymous; QR hợp lệ/sai/khác Showtime; trạng thái provider              |
| Giá trị biên          | Chọn 0, 1, 9, 10, 11 ghế; ngay trước/đúng/sau hạn giữ 10 phút; buffer 14/15/16 phút; số vào 0, 1, remaining, remaining + 1 |
| Bảng quyết định       | SUCCESS kết hợp xác thực callback, amount/currency/reference, trạng thái ghế; quyền truy cập theo role/status/CSRF         |
| Chuyển trạng thái     | AVAILABLE → HELD → BOOKED hoặc AVAILABLE; FAILED → retry; QR chưa dùng → dùng một phần → USED                              |
| Use case              | Đăng ký đến mua và mở lại vé; Admin tạo lịch; Staff nhận từng nhóm                                                         |
| Dự đoán lỗi           | Double click, callback lặp, mất phản hồi, refresh/back, client sửa payload, URL thiếu bước, browser đóng đột ngột          |

### 5.2. Nhóm kịch bản và kết quả mong đợi

| ID        | Yêu cầu           | Kịch bản và kết quả mong đợi                                                                                                                                                                                                                                      | Mức / cách chạy                            |
| --------- | ----------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------ |
| BB-ID-01  | ID-01             | Đăng ký email hợp lệ → tài khoản chờ xác minh; gửi mã số 6 chữ số; mã đúng mới kích hoạt. Email trùng, dữ liệu sai, mã sai/hết hạn không kích hoạt; có nhập mã và resend                                                                                          | P1; UI + API                               |
| BB-ID-02  | ID-01/02          | Google do server xác thực với email_verified=true tạo Customer ACTIVE không gửi mã. Claim thiếu/false bị từ chối; email trùng không tự liên kết; liên kết rõ ràng khi Customer đang đăng nhập giữ nguyên identity và không cấp quyền Admin/Staff                  | P0; UI + API                               |
| BB-ID-03  | ID-02/04          | Đăng nhập đúng/sai, chưa xác minh, logout và truy cập lại; sửa role trong browser không cấp quyền. Anonymous/Customer/Staff gọi Admin API và Customer gọi check-in đều bị server từ chối                                                                          | P0; UI + API                               |
| BB-ID-04  | ID-03             | Chỉ Customer ACTIVE có email verified hiện hành, kể cả Google chưa có password, được reset; Admin/Staff không nhận/dùng token, gồm token Admin cũ. Token một lần/30 phút, giữ ID/role/Google link và vô hiệu session cũ                                           | P1; UI + API; G2 cần đổi role expectations |
| BB-ID-05  | ID-05             | Chỉ Customer sửa tên/điện thoại của mình; Admin/Staff bị chặn ở server và không có edit UI. Không sửa role/email qua form này. Đổi email giữ email cũ active đến khi email mới duy nhất được xác minh; ID/Booking/Ticket giữ nguyên; reset dùng email hiện hành   | P1; UI + API; G2/đổi email chờ triển khai  |
| BB-ID-06  | ID-04             | Admin đổi tài khoản đã verified giữa ACTIVE/SUSPENSE; SUSPENSE chặn password/Google và session cũ ở request tiếp theo; khôi phục cần login mới. Không đổi status chính Admin đang thao tác hoặc bỏ qua xác minh                                                   | P0; UI + API                               |
| BB-CAT-01 | CAT-01            | Tạo/sửa Movie hợp lệ; thiếu trường/sai duration/trùng slug bị từ chối và giữ dữ liệu nhập. Sửa gây xung đột lịch bị từ chối. Upload hợp lệ trả URL; file sai loại/quá cỡ/giả MIME bị chặn, lỗi Storage cho phép thử lại và không tạo Movie giả                    | P1; UI + API                               |
| BB-CAT-02 | CAT-02            | Browse/search/filter/chi tiết trả đúng phim; dữ liệu rỗng có thông báo. Khả dụng tại Location được suy từ Showtime; Archived không xuất hiện trong active catalog                                                                                                 | P1; UI + API                               |
| BB-CAT-03 | CAT-03, NFR-07    | Chỉ archive khi không có Showtime tương lai; phim Archived không tạo Showtime mới; Ticket/Booking cũ vẫn đọc được                                                                                                                                                 | P1; API + UI khi R2 sẵn sàng               |
| BB-VEN-01 | VEN-01/02, NFR-08 | Chọn đúng Cinema theo Location, Hall theo Cinema; gán template khi Hall chưa dùng. Sau khi Hall đã có Showtime, đổi layout bị từ chối kể cả không còn lịch tương lai                                                                                              | P1; API + UI                               |
| BB-SCH-01 | SCH-01            | Phim 120 phút bắt đầu 19:00: cùng Hall lúc 21:14 bị từ chối, 21:15/21:16 hợp lệ; kiểm tra overlap theo cả hai phía. Khác Hall cho phép cùng giờ; thông báo nêu xung đột                                                                                           | P1; API + UI                               |
| BB-SCH-02 | SCH-01            | Xóa Showtime không có confirmed Booking được phép; có ít nhất một confirmed Booking thì bị chặn và vé còn nguyên                                                                                                                                                  | P1; API + UI                               |
| BB-BKG-01 | BKG-01/02/03      | Layout đúng Hall; AVAILABLE chọn được, HELD/BOOKED không chọn được. Chọn 10 ghế vẫn bỏ chọn được nhưng không thêm ghế thứ 11; request >10 bị server từ chối không tạo hold; 0 ghế không tạo hold                                                                  | P1; UI + API                               |
| BB-BKG-02 | BKG-03            | Hold thành công bắt đầu 10 phút tại thời điểm server tạo hold. Reload/retry không gia hạn. Timeout trả ghế AVAILABLE; kết thúc booking/session được phát hiện thì giải phóng; đóng browser không phát hiện vẫn có timeout                                         | P1; UI + API                               |
| BB-BKG-03 | BKG-04, NFR-03    | Hai Customer xác nhận cùng E5 gần đồng thời: đúng một người có hold; người thua nhận lỗi và quay lại chọn ghế. Với tập ghế giao nhau, request thất bại không để lại hold một phần                                                                                 | P0; hai phiên browser + API đồng thời      |
| BB-BKG-04 | BKG-01            | Tất cả BOOKED: vẫn thấy Showtime, disabled, nhãn Sold Out. Tất cả HELD hoặc trộn HELD/BOOKED chưa kín BOOKED: không gắn Sold Out; trạng thái cập nhật khi ghế được thả                                                                                            | P1; UI + API                               |
| BB-PAY-01 | PAY-01, NFR-06    | Double click Pay giữ một active attempt; FAILED có thể retry trong hold cũ, attempt mới cùng Booking, attempt cũ không active; hết hold không tạo retry bình thường                                                                                               | P0; UI + API                               |
| BB-PAY-02 | PAY-02            | SUCCESS hợp lệ → CONFIRMED, ghế BOOKED, đúng một Ticket/QR cho Booking. Callback trùng không thêm vé/charge. Client tự gửi cờ thành công không xác nhận Booking                                                                                                   | P0; API + UI                               |
| BB-PAY-03 | PAY-02            | FAILED giữ HELD đến hạn gốc; CANCELLED thả ghế ngay trừ khi có status provider có thẩm quyền chứng minh khác; UNKNOWN truy vấn provider và không tự coi FAILED                                                                                                    | P0; fake provider + API + UI               |
| BB-PAY-04 | PAY-02            | PENDING giữ ghế trong hold; tại timeout kiểm tra status/cancel tùy provider, thả nếu chưa xác nhận thành công. Không refund giao dịch chưa capture; có capture cần reversal khi phải đảo giao dịch                                                                | P0; fake provider + API                    |
| BB-PAY-05 | PAY-02            | Late SUCCESS: toàn bộ ghế AVAILABLE thì xác nhận; bất kỳ ghế đã BOOKED bởi người khác thì không cấp vé, yêu cầu reversal và lưu audit. Ghế HELD bởi Booking khác không được chiếm; quy trình resolution chi tiết cần làm rõ                                       | P0; fake provider + API                    |
| BB-PAY-06 | PAY-01/02, NFR-01 | Sai signature/auth, transaction/Booking/attempt reference, amount/currency/state bị từ chối; replay không lặp hiệu ứng. Quote mỗi attempt bất biến, callback theo provider amount/currency đã lưu; không tin tỷ giá browser và không đổi giá Booking/ghế/hạn hold | P0; API                                    |
| BB-TCK-01 | TCK-01/02, NFR-07 | Vé đủ Movie/Cinema/Showtime/Seats/tên khách/Booking ID/QR/giá; mở lại sau logout/đóng browser. Upcoming mua >30 ngày vẫn hiện; past trong cửa sổ lịch sử hiện, ngoài cửa sổ ẩn nhưng không xóa; Customer không xem vé người khác/không hủy vé confirmed           | P0; UI + API                               |
| BB-VAL-01 | TCK-03            | Booking 5 ghế: scan không tiêu lượt; check-in 3 rồi 2 bằng cùng QR → còn 2 rồi 0, chỉ USED sau nhóm cuối. Lượt vào không làm ghế BOOKED thành AVAILABLE                                                                                                           | P0; UI + API                               |
| BB-VAL-02 | TCK-03            | QR sai/khác Showtime/fully used; count 0/âm/lẻ/thiếu/vượt remaining đều bị từ chối không đổi count; staff có thể xác nhận nhóm nhỏ hơn hợp lệ                                                                                                                     | P0; UI + API                               |
| BB-VAL-03 | TCK-03            | Hai staff tranh 2 lượt còn lại không vượt E; đồng bộ với refund creation/resolution theo D06. Retry cùng request ID/payload trả kết quả cũ, một audit; đổi payload cùng ID bị từ chối. Nhóm sau dùng ID mới với QR cũ                                             | P0; API đồng thời + UI                     |
| BB-VAL-04 | VEN-01, TCK-03    | Opening/closing riêng mỗi Cinema bắt buộc, không âm. Server chấp nhận đúng hai biên, từ chối trước/sau; nhóm mới sau closing bị chặn; retry request đã xử lý vẫn trả kết quả cũ                                                                                   | P0; API + UI                               |
| BB-ADM-01 | ID-04             | Admin xem Overview, danh sách Movie/User/Booking qua tất cả trang, Booking mọi ngày/trạng thái; cache không lộ sang tài khoản khác, 401/403 xóa nội dung; điều hướng giữ layout; không có thao tác hủy Booking                                                    | P1; UI + API                               |
| BB-UI-01  | Luồng web         | 404, lỗi API/retry, thiếu Movie/Showtime/seats có hướng phục hồi đúng, không tự tạo hold/payment; kiểm tra keyboard, desktop và viewport 375px; session đang tải không nhảy sai về login                                                                          | P2; TestCafe + thủ công                    |

### 5.3. Bảng quyết định mẫu cho payment SUCCESS

| Callback xác thực và dữ liệu khớp | Thời điểm / ghế                                         | Kết quả                                                                       |
| --------------------------------- | ------------------------------------------------------- | ----------------------------------------------------------------------------- |
| Không                             | Bất kỳ                                                  | Không xác nhận Booking, không cấp Ticket                                      |
| Có                                | Hold còn hạn, toàn bộ ghế thuộc hold hợp lệ của Booking | Xác nhận một lần; BOOKED; một Ticket/QR                                       |
| Có                                | Sau expiry, toàn bộ ghế AVAILABLE                       | Kiểm tra và chiếm ghế nguyên tử rồi xác nhận một lần                          |
| Có                                | Sau expiry, có ghế BOOKED bởi Booking khác              | Không cấp Ticket; yêu cầu reversal phù hợp và audit                           |
| Có                                | Sau expiry, có ghế HELD bởi Booking khác                | Không xác nhận/chiếm hold khác; ghi nhận đối soát, cần chốt resolution cụ thể |
| Có, là bản lặp đã xử lý           | Bất kỳ                                                  | Không tạo thêm charge, Ticket hoặc hiệu ứng trạng thái                        |

## 6. Kế hoạch White-box testing

### 6.1. Kỹ thuật và đo độ bao phủ

- **Statement coverage:** xác định dòng lệnh đã/chưa chạy trong use case và adapter liên quan.
- **Branch coverage:** chạy cả nhánh chấp nhận/từ chối của validation, authorization, timeout và state transition; bao phủ từng kết quả provider.
- **Condition coverage:** thay đổi riêng từng điều kiện trong biểu thức kết hợp, ví dụ signature hợp lệ nhưng amount sai hoặc thời gian hợp lệ nhưng remaining không đủ. Branch coverage không tự chứng minh mọi điều kiện đã được kiểm tra.
- **Basis path testing:** vẽ control-flow graph cho use case rủi ro cao khi code sẵn sàng, xác định đường đi độc lập và thiết kế dữ liệu cho từng đường; không yêu cầu bao phủ mọi tổ hợp đường đi vô hạn.
- **Loop testing:** với danh sách ghế, lịch chiếu hoặc kết quả phân trang, kiểm tra rỗng, một phần tử, nhiều phần tử và lỗi ở đầu/giữa/cuối; đặt lỗi giữa tập ghế để kiểm tra rollback toàn bộ.
- **Transaction và concurrency:** dùng PostgreSQL test, transaction/connection độc lập và điểm đồng bộ request; mock repository đơn thuần không đủ chứng minh tính nguyên tử.

Mục tiêu đề xuất cho code nghiệp vụ được triển khai trong phạm vi đợt kiểm thử: statement coverage ≥80%, branch coverage ≥80%; tất cả nhánh nghiệp vụ P0 và đường từ chối bảo mật phải có test. Nhóm rà soát mục tiêu trước khi dùng làm cổng nghiệm thu. Báo cáo coverage theo module, nêu denominator, code loại trừ và nhánh không tới được; không dùng số tổng để che thiếu test P0. Hiện chưa có số đo coverage trong test plan.

### 6.2. Nhóm cấu trúc cần kiểm chứng

| ID        | Cấu trúc / nhánh cần chạy                                                                                                       | Assertion bên trong                                                                                                                         | Ưu tiên |
| --------- | ------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------- | ------- |
| WB-ID-01  | Registration và challenge: email mới/trùng, code đúng/sai/hết hạn, resend, lỗi gửi mail                                         | Chỉ activate sau xác minh; mail lỗi rollback account/challenge phù hợp; không lưu password plaintext                                        | P1      |
| WB-ID-02  | OIDC validation và linking: signature/issuer/audience/nonce/state/email_verified; provider + sub trùng/khác; callback đồng thời | Không tin userinfo để ghi đè claim chưa verified; một Customer/link cho cùng subject; giữ ID/email/role; không tự merge theo email          | P0      |
| WB-ID-03  | Security chain: anonymous/role sai/role đúng, CSRF thiếu/đúng, SUSPENSE, session version thay đổi, reset token                  | Server chặn trước mutation; reset token hashed, một lần/30 phút; reset/profile/status bảo toàn identity và invalidation đúng                | P0      |
| WB-CAT-01 | Tạo/sửa Movie: field validation, duplicate slug, genre, upload signature/size, Storage lỗi                                      | Lỗi không ghi một phần Movie/genre; upload bị chặn không gọi Storage; cache invalidation thành công; late read không ghi đè mutation        | P1      |
| WB-VEN-01 | Đổi layout trước/sau Hall được dùng; opening/closing thiếu/âm/0/dương                                                           | Chặn thay đổi layout lịch sử ở server/persistence; không thêm giá trị cửa sổ mặc định toàn cục                                              | P1      |
| WB-SCH-01 | Interval overlap và buffer theo hai phía, khác Hall; delete với confirmed count 0/1/n; Movie Archived                           | Chỉ lịch hợp lệ được commit; lỗi không đổi lịch/quan hệ lịch sử                                                                             | P1      |
| WB-BKG-01 | Acquire tập ghế: tất cả available, có ghế xung đột, >10, request đồng thời                                                      | Check-and-acquire cùng transaction; không hold một phần; kiểm tra khóa/conditional write và constraint bằng DB thật                         | P0      |
| WB-BKG-02 | Expiry trước/đúng/sau deadline; tác vụ expiry lặp; expiry đua callback SUCCESS                                                  | Deadline gốc không gia hạn; cleanup không giải phóng BOOKED; trạng thái Booking/Seat/Ticket thống nhất sau hai thứ tự thực thi              | P0      |
| WB-PAY-01 | Tạo attempt khi chưa có/đang có/đã failed, duplicate Pay đồng thời, retry hết hạn                                               | Tối đa một active attempt; cùng Booking; key idempotency theo attempt; quote không đổi khi lặp                                              | P0      |
| WB-PAY-02 | Mọi nhánh SUCCESS/FAILED/CANCELLED/UNKNOWN/PENDING; status query timeout/lỗi; callback lặp/sai                                  | Verify trước mutation; UNKNOWN có query; không refund khi chưa capture; retry không kéo dài hold; không duplicate charge/Ticket             | P0      |
| WB-PAY-03 | Late SUCCESS khi toàn bộ AVAILABLE/có BOOKED/có HELD; reversal thành công/lỗi/lặp                                               | Acquire và confirm nguyên tử; không chiếm ghế khác; không mất audit; không gửi reversal trùng; lỗi provider giữ dấu vết cần xử lý           | P0      |
| WB-TCK-01 | Issuance lặp, ownership, upcoming/past, archived reference, QR recover sai key/cipher/hash                                      | Unique một Ticket cho Booking; lọc theo principal; dữ liệu cũ còn nguyên; QR phục hồi đúng token, lỗi không lộ credential                   | P0      |
| WB-VAL-01 | Remaining đủ/thiếu/0, count sai, QR khác Showtime, check-in đồng thời                                                           | Cập nhật admitted nguyên tử, không vượt purchased; count và audit commit cùng nhau; QR chỉ lock lúc đủ; seat vẫn BOOKED                     | P0      |
| WB-VAL-02 | Request ID mới/lặp/đổi payload; trước/đúng/sau cửa sổ, lặp sau closing                                                          | Kiểm tra idempotency giữ kết quả cũ không tăng count/audit; mỗi nhóm mới dùng server time và cấu hình đúng Cinema                           | P0      |
| WB-ARC-01 | Application contracts, module ownership và lỗi giữa các bước                                                                    | Không đọc repository module khác; shared không chứa nghiệp vụ; lỗi giữa thao tác không tạo trạng thái Booking/Seat/Payment/Ticket mâu thuẫn | P1      |

Ví dụ đường đi cần kiểm chứng với acquire `[E5, E6]`: cả hai AVAILABLE → commit cả hai; E5 không còn AVAILABLE → không giữ ghế nào; E5 AVAILABLE nhưng E6 xung đột → rollback E5; hai transaction cùng xin E5 → một commit, một bị từ chối. Báo cáo cả phản hồi và trạng thái lưu cuối cùng.

## 7. Môi trường và dữ liệu kiểm thử

### 7.1. Môi trường

- Backend JDK 21, Maven Wrapper; frontend Node/npm theo [framework setup](../setup/frameworks.md), Chrome và TestCafe của repository.
- Profile test tách development/production. Test thay đổi dữ liệu chỉ dùng PostgreSQL riêng qua `TEST_DB_*`; không dựa vào fallback database dự án của startup smoke test để chạy mutation.
- Backend integration Identity hiện yêu cầu DB loopback `identity_tests`. Runner browser Identity sử dụng DB riêng `identity_browser_tests` trong container `movie-ticket-identity-tests`, tránh đụng dữ liệu integration.
- Áp dụng migration cần thiết chỉ trên DB test theo [Identity setup](../design/identity.md) và [migration README](../../backend/src/main/resources/db/migration/README.md). Ghi phiên bản migration trong report.
- Email/Google/Storage dùng fixture hoặc adapter giả cục bộ trong tự động hóa. Fake Payment Provider phải điều khiển được outcome, delay, callback lặp, status query và lỗi reversal trước khi chạy các case Payment.
- Kiểm tra hợp đồng provider thật trong môi trường kiểm soát: SePay Test Mode, PayPal Sandbox với tài khoản test. Không dùng live transaction hoặc dữ liệu thẻ thật. Khả năng query/cancel/refund phải xác minh theo provider, không giả định fake phản ánh đầy đủ API thật.
- Thời gian lưu/so sánh bằng instant; ghi múi giờ hiển thị Asia/Ho_Chi_Minh. Test biên sử dụng clock được kiểm soát nếu code hỗ trợ; vẫn cần kiểm chứng một hold 10 phút thực tế, không chỉ sửa đồng hồ browser.

### 7.2. Bộ dữ liệu

| Nhóm           | Dữ liệu cần chuẩn bị                                                                                                                                       |
| -------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Tài khoản      | Anonymous; hai Customer ACTIVE khác nhau; Customer pending/SUSPENSE; Google chưa có password; Admin ACTIVE/verified và Admin không đủ điều kiện; hai Staff |
| Venue          | Hai Location cấu hình ở Việt Nam; hai Cinema có cửa sổ check-in khác nhau; ít nhất hai Hall; layout chưa dùng và layout đã từng dùng                       |
| Movie/Showtime | Active/Archived, phim 120 phút; lịch 19:00 và các mốc 21:14/21:15/21:16; khác Hall cùng giờ; lịch có/không confirmed Booking                               |
| Ghế            | E5/E6 AVAILABLE, HELD, BOOKED; Showtime toàn HELD, toàn BOOKED, trạng thái hỗn hợp; Hall đủ hơn 10 ghế                                                     |
| Payment        | Mọi outcome, callback sai từng field, duplicate/out-of-order, retry, expiry, capture/non-capture; quote khác Booking currency                              |
| Ticket         | Booking 1 và 5 ghế; count 0/3/5; QR sai/khác Showtime; vé upcoming mua >30 ngày; past quanh biên 30 ngày; phim Archived; vé thuộc Customer khác            |
| Upload         | Ảnh đúng định dạng/kích thước, rỗng, quá giới hạn, MIME giả và Storage unavailable                                                                         |

Seed qua helper xác định được, dùng namespace riêng cho từng lần chạy; mỗi case biết ID dữ liệu của mình và dọn đúng dữ liệu test. Không commit secrets, password tài khoản thật hoặc thông tin cá nhân. Không chạy song song các suite reset cùng database.

## 8. Kiểm thử phi chức năng

| Yêu cầu       | Cách thực hiện và tiêu chí                                                                                                                                                                                 |
| ------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| NFR-01/02     | Kiểm tra HTTPS khi tích hợp provider, callback authentication, secure session cookie/CSRF theo môi trường; xác nhận password dùng secure hash; không lưu/log raw card/bank credentials hoặc token nhạy cảm |
| NFR-03/06     | Chạy tranh chấp acquire/Pay/callback nhiều thứ tự và kiểm tra invariant DB; không trùng quyền sở hữu ghế, active attempt, charge hoặc Ticket                                                               |
| NFR-04/05     | Chạy ít nhất 50 phiên Customer đồng thời; đo seat-availability p95 ≤2 giây dưới workload đã mô tả; ghi cả lỗi và timeout, không loại request lỗi để làm đẹp p95                                            |
| NFR-07/08     | Archive không phá liên kết lịch sử; layout của Hall đã dùng không thay đổi; đối chiếu snapshot/quan hệ trước và sau                                                                                        |
| Giao diện web | Chrome desktop và viewport mobile 375px; thao tác bằng bàn phím, focus, trạng thái loading/empty/error. Trình duyệt khác kiểm tra bổ sung khi nhóm chốt ma trận hỗ trợ                                     |

Workload hiệu năng đề xuất cho lần đầu: dữ liệu ít nhất 100 Showtime, mỗi Hall ít nhất 50 ghế; ramp-up 2 phút lên 50 phiên, giữ tải 10 phút, lặp 3 lần trên môi trường cố định. Từng phiên xem Showtime/seat availability, chọn ghế và tạo hold; một phần phiên thanh toán fake và một nhóm riêng tranh cùng ghế. Đây là thiết kế phép đo cần nhóm rà soát, không phải chỉ tiêu nghiệp vụ mới. Ghi rõ tỷ lệ thao tác, think time, tổng request, pool DB, CPU/RAM, độ trễ mạng và chính sách cleanup trước khi kết luận. Không chạy tải trên provider ngoài hoặc môi trường vận hành.

## 9. Hiện trạng tự động hóa và khoảng trống

| Khu vực                          | Tài sản hiện có                                                                                                                                                                              | Giới hạn và bước tiếp theo                                                                                              |
| -------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------- |
| Identity                         | [ID-T01–22](../../tests/test-cases/identity.md), JUnit/security/integration và [identity.test.js](../../tests/e2e/testcafe/identity.test.js)                                                 | Browser chạy backend thật với Google/Resend fixture cục bộ; smoke deployed proxy/cookie và consent Google cần đợt riêng |
| Account/Tickets read             | [ACC-01–14](../../tests/test-cases/customer-account.md), MyTicketsTests, TicketQrTokensTests, account/account-session TestCafe                                                               | UI mock API không chứng minh ticket issuance hoặc admission thật; bổ sung tích hợp xuyên Booking/Payment/Tickets        |
| Admin                            | [Dashboard](../../tests/test-cases/admin-dashboard.md), [management](../../tests/test-cases/admin-management.md), [Movie](../../tests/test-cases/admin-movies.md), backend tests và TestCafe | UI dùng mock API; authorization và persistence kiểm riêng; cần ghép luồng backend theo từng chức năng sẵn sàng          |
| Recovery                         | [Page recovery cases](../../tests/test-cases/page-recovery.md), page-recovery TestCafe                                                                                                       | Kiểm chứng navigation/UI, không tạo hold/payment                                                                        |
| Venue/Scheduling/Booking/Payment | Yêu cầu, thiết kế và demo frontend                                                                                                                                                           | Cần bổ sung đặc tả chi tiết, unit/integration, fixture provider và E2E qua backend trước khi xác nhận đạt               |
| Ticket Validation                | [VAL-01–18](../../tests/test-cases/ticket-validation.md)                                                                                                                                     | Đặc tả có sẵn; browser workflow còn chờ triển khai; cần test DB đồng thời/idempotency và audit                          |
| Coverage và tải                  | Mục tiêu trong kế hoạch này                                                                                                                                                                  | Cần cấu hình JaCoCo và bộ phát tải; chưa có báo cáo đo trong phạm vi tài liệu                                           |

Không suy ra Pass từ việc có file test hoặc từ UI mock thành công. Report phải ghi rõ unit/mock integration/real DB/browser với fake provider/sandbox, cùng kết quả thực tế của từng lớp.

## 10. Trình tự thực hiện

1. **Chuẩn bị:** QA rà yêu cầu/AC, tách các biến thể BB/WB thành case chi tiết, xác định dữ liệu và truy vết; developer chuẩn bị test seam, fixture và DB riêng. Chốt các điểm chưa rõ ảnh hưởng đợt chạy.
2. **White-box theo module:** chạy unit/security/adapter, integration transaction và coverage cho phần đã triển khai; developer sửa lỗi và QA rà nhánh rủi ro còn thiếu.
3. **Black-box chức năng:** API và TestCafe cho luồng đúng, validation, quyền, lỗi/phục hồi; tách suite mock và suite backend thật.
4. **Tích hợp rủi ro cao:** tranh ghế, expiry đua callback, Pay/callback lặp, late SUCCESS, check-in đồng thời; đối chiếu invariant DB và audit sau từng lần.
5. **NFR và hồi quy:** tải 50 phiên, biên thời gian, lịch sử, desktop/mobile; retest lỗi đã sửa và chạy các module liên quan.
6. **Báo cáo/nghiệm thu:** tổng hợp kết quả, coverage, lỗi tồn đọng, case blocked/not run và rủi ro; người phụ trách dự án quyết định nghiệm thu theo phạm vi phát hành.

Lịch cụ thể, người phụ trách từng case và thời lượng được nhóm gán trong sprint hiện hành sau khi chốt tính sẵn sàng; không lấy tỷ lệ tiến độ trong backlog cũ làm kết quả kiểm thử. Phân vai: QA phụ trách thiết kế/truy vết/báo cáo, developer phụ trách unit/integration và sửa lỗi, người quản lý môi trường phụ trách DB/fixture, chủ dự án duyệt phạm vi và rủi ro tồn đọng.

### 10.1. Lệnh hiện có

Chạy từ repository root trong PowerShell sau khi chuẩn bị môi trường theo [running tests](../setup/running-tests.md). Các lệnh này phục vụ đợt thực thi, không cần chạy chỉ để cập nhật test plan.

```powershell
# Lint và build frontend, không phải unit tests
npm.cmd run lint:frontend
npm.cmd run build:frontend

# Kiểm tra kết nối browser, không kiểm chứng nghiệp vụ
npm.cmd run test:e2e:browser

# Các suite UI dùng mock API, runner tự khởi động Vite
npm.cmd run test:e2e:pages

# Backend tests; phải cấu hình DB riêng trước phần có ghi dữ liệu
Push-Location backend
.\mvnw.cmd test
Pop-Location

# Identity browser: cần Docker test DB và backend JAR đã build theo setup
npm.cmd run test:e2e:identity
```

Runner pages hiện chọn các suite `page-recovery`, `account`, `account-session`, `admin-dashboard`, `admin-movies`; có thể lọc bằng `PAGE_TEST_SUITES`. Chưa có lệnh coverage/load hoặc E2E toàn bộ Payment/Validation để coi là sẵn chạy; bổ sung chúng cùng phần triển khai tương ứng.

## 11. Điều kiện bắt đầu, kết thúc và tạm dừng

### 11.1. Bắt đầu đợt chạy

- Có baseline yêu cầu/AC, build/commit, phạm vi và danh sách case được rà soát.
- Test environment/DB/fixture hoạt động, seed tái lập được, tài khoản đủ role; có quyền thu thập log và kiểm tra trạng thái lưu.
- Unit/build phù hợp đã qua; smoke môi trường thành công; quyết định chưa rõ không ảnh hưởng case sắp chạy hoặc case được đánh dấu Blocked.

### 11.2. Tiêu chí kết thúc đề xuất

- 100% case P0 và P1 thuộc phạm vi phát hành đã thực thi và Pass; không còn lỗi Critical/High chưa xử lý. Case Blocked/Not Run không được tính là Pass.
- Không vi phạm invariant ghế/Booking/attempt/Ticket/admitted count; mục tiêu NFR-04/05 được đo trong môi trường và workload đã thống nhất.
- Có báo cáo coverage theo mục 6; nhánh P0 có bằng chứng kiểm chứng. Coverage và các ngoại lệ được rà soát cùng kết quả test.
- Lỗi P2 tồn đọng có đánh giá tác động và người chịu trách nhiệm; người phụ trách nghiệm thu chấp nhận rõ ràng nếu còn. Phần R2/chưa triển khai được ghi riêng và không báo đạt cho toàn hệ thống.
- Có traceability, báo cáo cuối và bằng chứng đủ tái lập. Tiêu chí này là đề xuất quản lý đợt test, không tự sửa yêu cầu sản phẩm.

### 11.3. Tạm dừng và tiếp tục

Tạm dừng suite bị ảnh hưởng nếu DB test không được cách ly, seed hỏng, fixture sai hợp đồng, build không khởi động hoặc có lỗi P0 khiến kết quả sau đó không đáng tin. Giữ log và snapshot cần thiết, ghi nguyên nhân, khoanh vùng case bị ảnh hưởng. Tiếp tục sau khi khắc phục, reset đúng dữ liệu test và smoke lại; chạy lại các case phụ thuộc kết quả cũ.

## 12. Quản lý lỗi và bằng chứng

Mỗi lỗi ghi: defect ID, BB/WB/test case và requirement, commit/build, môi trường, precondition/data ID, bước tái hiện, expected/actual, severity/priority, screenshot/log đã che dữ liệu nhạy cảm và trạng thái xử lý. Phân severity: Critical cho mất tính nhất quán tiền/ghế/lượt vào hoặc vượt quyền; High cho luồng chính bị chặn/sai; Medium cho chức năng phụ có cách xử lý tạm thời; Low cho hiển thị nhỏ. Priority xử lý do nhóm xác định theo tác động và lịch phát hành.

Kết quả dùng `Pass`, `Fail`, `Blocked`, `Not Run`, kèm lý do; lỗi được sửa phải retest trên build mới và hồi quy liên quan. Chỉ đánh dấu đóng khi có bằng chứng đạt.

| Đầu ra                                        | Nơi lưu                                                        |
| --------------------------------------------- | -------------------------------------------------------------- |
| Test plan                                     | `docs/test/test-plan.md`                                       |
| Test case chi tiết                            | `tests/test-cases/`                                            |
| Mapping requirement/AC/case/automation/result | `tests/traceability/`                                          |
| Script và dữ liệu tái lập không nhạy cảm      | `tests/e2e/testcafe/`, `tests/test-data/`, backend test source |
| Screenshot, log, coverage và báo cáo máy sinh | `artifacts/` được ignore; tách thư mục theo lần chạy           |
| Báo cáo tổng kết được rà soát                 | `docs/reports/`, liên kết kết quả và bằng chứng theo lần chạy  |

Mẫu dòng kết quả: `Run ID | Commit | Requirement/AC | Case ID | BB/WB | Lớp kiểm thử | Môi trường | Expected | Actual | Status | Defect | Evidence`. Báo cáo tổng hợp tách số Pass/Fail/Blocked/Not Run và số chưa có automation; không gộp case ngoài phạm vi vào tỷ lệ đạt.

## 13. Rủi ro và điểm cần làm rõ

| Rủi ro / điểm mở                                              | Cách xử lý trong kế hoạch                                                                                                                                                                                                                |
| ------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Late SUCCESS gặp ghế đang HELD bởi Booking khác               | Kiểm tra không xác nhận/không chiếm hold khác; cần chốt cách chờ/đối soát/reversal trước kết luận về resolution cuối                                                                                                                     |
| Provider có thể không có query/refund/cancel như fake         | Kiểm tra contract trên test environment và thống nhất quy trình resolution có audit, gồm lỗi/tác vụ thủ công nếu cần                                                                                                                     |
| Tỷ giá, currency, rounding của PayPal chưa chốt toàn bộ       | Kiểm tra quote bất biến/không tin client ngay; kỳ vọng số tiền cụ thể chờ cấu hình và quy tắc được duyệt                                                                                                                                 |
| Mốc tính lịch sử 30 ngày còn cần thống nhất                   | Reader hiện có hành vi theo issued_at, giữ upcoming và cửa sổ check-in; hồi quy theo [customer-account design](../design/customer-account.md). Tách test biên nghiệp vụ chờ chốt mốc, không âm thầm chọn purchase/showtime làm chuẩn mới |
| Checkout/demo hoặc mock API tạo cảm giác đã hoàn tất tích hợp | Gắn nhãn môi trường/lớp test; yêu cầu API + DB và provider fixture/sandbox cho các kết luận thanh toán/giữ ghế/phát hành vé                                                                                                              |
| Test thời gian/concurrency dễ không ổn định                   | Clock kiểm soát, điểm đồng bộ, dữ liệu riêng, kiểm tra trạng thái cuối và lặp có ghi số lần; không chỉ thêm sleep tùy ý                                                                                                                  |
| Session nằm trong một backend instance                        | Test restart buộc đăng nhập lại; không mặc định shared session hoặc scale nhiều instance                                                                                                                                                 |
| Coverage/load tool và workflow còn thiếu                      | Ghi task bổ sung, owner và trạng thái Blocked/Not Run phù hợp; không báo hoàn tất vì có kế hoạch                                                                                                                                         |
