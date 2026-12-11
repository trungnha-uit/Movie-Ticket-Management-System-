# Kế hoạch đối chiếu và sửa ứng dụng theo SRS

ADR 0024 cập nhật D07 và G6 cho đồ ăn mua cùng vé online, nhận ở lần check-in
thành công đầu tiên và hoàn tiền cùng các ghế cuối cùng của Booking.
[Quyết định nghiệp vụ](../adr/0024-online-concession-purchases.md)

Cập nhật live 17/11/2026: đã áp V3–V5 thành migration Supabase `20261117152331`, một transaction có điểm khôi phục riêng, kiểm chứng 42 bảng bật RLS và toàn bộ dữ liệu cột cũ của 22 bảng khớp fingerprint. [Biên bản](../database/supabase-deployment-2026-11-17.md) thay thế các ghi chú “chưa áp live” ở các lần bàn giao trước. G1–G11 vẫn chưa hoàn tất toàn luồng API/UI/provider/backup/archive; không đánh dấu các gói xong chỉ vì DB đã nâng cấp.

Ngày đối chiếu: 16/11/2026. Trạng thái: kế hoạch, chưa triển khai thay đổi ứng dụng.

Cập nhật phần DB 17/11/2026: đã thêm V3/V4/V5 sau V1+V2 và sinh [current_db.sql](../database/current_db.sql) 42 bảng; giữ bản xuất gốc. [53 kiểm tra SQL](../../tests/test-data/check-database-alignment.mjs) đã pass trên PostgreSQL cô lập, gồm DB mới và nâng cấp có dữ liệu. Đây là phần persistence/constraint/function của G1/G2/G7/G8/G9/G10/G11, không đánh dấu hoàn tất API/UI/provider/backup/archive hoặc triển khai live. Xem [phạm vi đã sửa và việc tích hợp](../database/README.md). Chủ dự án chốt thêm: khoản điều chỉnh kỳ đóng hiển thị ngày đầu kỳ mở tiếp theo, giữ riêng ngày provider/ngày ghi.

Cập nhật 17/11/2026: D01–D10 đã được chủ dự án chốt và đồng bộ vào ADR 0008–0017 cùng đặc tả nghiệm thu. Hoàn tất quyết định/tài liệu không đồng nghĩa hoàn tất G1–G11; API/UI/provider/hạ tầng vẫn theo kế hoạch; phần migration và SQL test đã giao được ghi trong cập nhật DB ở trên. D10 chỉ xử lý DI-03; xác minh capability provider vẫn thuộc G6/G9.

## 1. Mục tiêu và căn cứ

Lấy [Software_Requirements_Specification.docx](../reports/Software_Requirements_Specification.docx), phiên bản 2.0 ngày 01/11/2026, làm đích triển khai theo yêu cầu của chủ dự án. Sửa code và mô hình dữ liệu theo SRS; không sửa SRS chỉ để hợp thức hóa code hiện tại. Những mâu thuẫn nghiệp vụ còn tồn tại được liệt kê ở mục 3, phải xử lý trước phần triển khai phụ thuộc chúng.

Đã tham khảo:

- [AGENTS.md](../../AGENTS.md), [CONTEXT.md](../../CONTEXT.md), [kiến trúc được duyệt](../design/software-structure.md).
- [Yêu cầu và backlog cũ](../requirements/online-movie-ticket-booking-project.md), [quyết định hoãn hủy Booking](admin-booking-cancellation-considerations.md).
- Các ADR 0001–0007 trong [docs/adr](../adr/), đặc biệt ADR 0003 về check-in nhóm, 0005 về provider/check-in, 0006 về Google và 0007 về poster.
- [Use_Case.docx](../reports/Use_Case.docx), phiên bản 2.0 ngày 06/11/2026; phần văn bản của [Sequence_Diagram.docx](../reports/Sequence_Diagram.docx), [Active_Diagram.docx](../reports/Active_Diagram.docx); các nguồn PlantUML liên quan UC-08, UC-17, UC-18, UC-25, UC-27 trong `docs/reports/Sequence_Diagrams_PlantUML/Sequence_Diagrams/`. Không dùng ảnh sơ đồ nhúng làm bằng chứng code đã triển khai.
- [Thiết kế checkout](../design/checkout-frontend.md), [migration README](../../backend/src/main/resources/db/migration/README.md), các test case Identity, Customer account, Admin, page recovery và Ticket Validation trong [tests/test-cases](../../tests/test-cases/).
- [Traceability hiện tại](../../tests/traceability/README.md), [TestCafe README](../../tests/e2e/testcafe/README.md), [test plan](../test/test-plan.md) và các test source liên quan.
- Code trong `frontend/src`, `backend/src/main/java`, SQL V1/V2 và danh mục test backend/TestCafe.

Folder thực tế là `docs/reports/`, không có yêu cầu phải tạo `docs/report/` mới. Các file DOCX được đọc trực tiếp từ XML của tài liệu, gồm nội dung trong bảng. Đây là đối chiếu tĩnh: không chạy ứng dụng, test, provider, migration hay truy vấn database triển khai. Có test source không đồng nghĩa test đã Pass; có SQL không đồng nghĩa chức năng đã hoạt động.

Phạm vi tác động: Identity, Catalog, Venue, Scheduling, Booking, Payment, Tickets, Ticket Validation; cần xác định chủ sở hữu application contract cho cấu hình và báo cáo. Giữ kiến trúc modular monolith, một React frontend, một Spring Boot backend và PostgreSQL. Không đặt business rule vào `shared`, không gọi repository/bảng của module khác từ application code.

## 2. Kết luận hiện trạng và bằng chứng

Ứng dụng mới đáp ứng một phần SRS. Identity, tạo phim Admin, đọc My Tickets và dashboard có code backend thực. Luồng mua vé hiện là demo. Không thể nghiệm thu toàn hệ thống theo SRS chỉ từ các màn hình hiện có.

Quy ước trạng thái: **Có nền tảng** = đã có code/test nguồn cho phần chính, vẫn cần nghiệm thu; **Một phần** = thiếu luồng hoặc có sai khác; **Thiếu** = chưa tìm thấy triển khai ứng dụng tương ứng; **Khác SRS** = hành vi/ràng buộc hiện tại trái yêu cầu được chỉ ra.

| Mã bằng chứng | File / vị trí                                                                                                                                                                                    | Phát hiện                                                                                                                                                                                                                                                    |
| ------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| E01           | `modules/identity/application/IdentityService.java`: `register`, `verify`, `resend`, `google`, `requestPasswordReset`, `resetPassword`; `IdentityController.java`; `IdentitySecurity.java`       | Có đăng ký/xác minh, Google, reset, session, BCrypt và phân quyền. Chưa thấy API đổi email. Các đường dẫn Java trong bảng này tương đối với `backend/src/main/java/com/se113/movie_ticket_ms/`.                                                              |
| E02           | `IdentityService.java`: `updateProfile`, khoảng dòng 154–164; `frontend/src/features/identity/account-page.tsx`, khoảng dòng 305–307                                                             | Cho CUSTOMER, ADMIN và CINEMA_STAFF sửa hồ sơ, khác SRS QD13 và UC-09 chỉ cho Customer. Test ACC-03/11/12 hiện còn kỳ vọng Admin/Staff sửa hồ sơ.                                                                                                            |
| E03           | `IdentitySecurity.java` và `GoogleAuthorizationRequests.java`; `frontend/src/features/identity/account-page.tsx`                                                                                 | Backend có intent liên kết Google; account page chưa có thao tác chủ động liên kết Google theo QD06. Không cần viết lại cơ chế liên kết đã có.                                                                                                               |
| E04           | `modules/catalog/api/AdminMoviesController.java`: GET/POST; `application/AdminMovies.java`: `create`, `list`; `frontend/src/features/admin/admin-movies.tsx`                                     | Có danh sách/tạo phim và upload poster. Chưa có application API sửa/archive phim.                                                                                                                                                                            |
| E05           | `frontend/src/demo-movie-data.ts`, `cinema-discovery.tsx`, `features/catalog/movie-list.tsx`, `movie-showtime.tsx`                                                                               | Catalog, chi tiết và suất chiếu đang dùng dữ liệu demo. Phim tạo qua Admin chưa trở thành nguồn catalog công khai.                                                                                                                                           |
| E06           | `frontend/src/features/booking/seat-selection.tsx`, `selection.ts`, `booking-limits.ts`                                                                                                          | Layout/trạng thái/giá demo; giới hạn cố định 10; nút tiếp tục chuyển URL, không gọi server giữ ghế. UI có cho bỏ chọn khi đạt giới hạn.                                                                                                                      |
| E07           | `frontend/src/features/payment/ticket-checkout.tsx`, `card-payment-fields.tsx`                                                                                                                   | Tính tổng tại browser, có đồ ăn và service fee; nhãn E-wallet; QR `DEMO_ONLY_NOT_A_PAYMENT`. Chưa tạo Attempt hay thu tiền/phát vé. Form thẻ là demo, cần thay bằng hosted fields của provider khi tích hợp.                                                 |
| E08           | Danh mục controller/application backend và `frontend/src/routes/app-routes.tsx`                                                                                                                  | Chưa thấy API công khai Catalog/Showtime/availability/hold, Payment orchestration, Venue/Scheduling management hoặc Staff workflow. Venue/Scheduling hiện có read contract phục vụ Tickets/dashboard; Booking chủ yếu có đọc và dashboard.                   |
| E09           | `backend/src/main/resources/db/migration/V1__movie_ticket_schema.sql`: dòng 154, 165, 174, 284, 298, 415                                                                                         | Cố định buffer 15 phút, hold 10 phút, Booking/check-in tối đa 10. Chưa có cấu hình có phiên bản và snapshot theo QD58.                                                                                                                                       |
| E10           | SQL V1: `bookings`, `payment_attempts`, `guard_booking_changes`, `assert_booking_consistency`, `forbid_history_change`                                                                           | Booking bắt buộc Customer ACTIVE đã xác minh; không có CASH; không cho rời CONFIRMED, thay số ghế/giá. Confirmation bắt buộc verified provider SUCCESS. Chưa đáp ứng khách vãng lai/tiền mặt/hoàn một phần.                                                  |
| E11           | SQL V1: `prepare_showtime`, khoảng dòng 395–425                                                                                                                                                  | Remove kiểm tra confirmed Booking; sửa nội dung kiểm tra HELD/CONFIRMED. Remove chưa có đủ kiểm tra HELD và Payment PENDING như QD27; chưa có Scheduling API.                                                                                                |
| E12           | SQL V1: `payment_reversals`, `guard_reversal_values`                                                                                                                                             | Có nền bảng reversal cho xử lý thanh toán nhưng chưa có refund request, Admin approval, ghế bị chặn và giữ ngân sách hoàn cộng dồn. Unique `(payment_attempt_id, operation_type)` không biểu diễn nhiều đợt hoàn một phần cùng khoản thu.                    |
| E13           | `modules/tickets/application/MyTickets.java`, `infrastructure/TicketQrTokens.java`, `api/MyTicketsController.java`                                                                               | Có đọc vé của principal Customer, phục hồi QR bảo mật và trạng thái nhóm. Chưa thấy use case phát hành vé sau thanh toán. Lọc lịch sử hiện dựa `issuedAt` và giờ đóng check-in, G7 phải đổi sang mốc Showtime.start theo D09/ADR 0016.                       |
| E14           | SQL V1: `check_in_ticket`; `tests/test-cases/ticket-validation.md`                                                                                                                               | Có hàm SQL check-in nguyên tử, request ID và cửa sổ từng rạp. Chưa có service/controller/UI Staff; tài liệu test xác nhận browser workflow còn chờ triển khai.                                                                                               |
| E15           | `modules/booking/infrastructure/AdminBookingRepository.java`: `totals`, `revenue`, `sales`; `application/AdminDashboard.java`; `frontend/src/features/admin/admin-dashboard.tsx`: `exportReport` | Doanh thu đang SUM Booking CONFIRMED/VND theo confirmed_at, chưa trừ refund hoặc lọc Sandbox qua khoản thu; chỉ kỳ 7/30/90 ngày. Có CSV, chưa có báo cáo lợi nhuận/chốt kỳ/xuất Excel theo UC-25. Top phim hiện theo ghế đã mua, không phải số người đã vào. |
| E16           | Migration README; `backend/pom.xml`; `tests/e2e/testcafe/*.test.js`; `docs/test/test-plan.md`                                                                                                    | Migration chưa được startup tự áp dụng, chưa có Flyway dependency theo README. Suite UI có mock; chưa có bằng chứng end-to-end Booking/Payment/Staff, đo tải hoặc backup/restore đáp ứng SRS. Không kết luận database triển khai chưa chạy V1 chỉ từ README. |

## 3. Các sai khác tài liệu cần xử lý trước code phụ thuộc

Yêu cầu hiện tại xác định SRS là đích. Các dòng dưới ghi rõ phần cần thay thế trong baseline cũ, không coi quy tắc cũ là lý do loại yêu cầu SRS khỏi backlog. Đã chốt và đồng bộ tài liệu D01 tại ADR 0008, D02 tại ADR 0009 ngày 16/11/2026, D03–D07 tại ADR 0010–0014 ngày 17/11/2026. Các quyết định này chưa triển khai các gói liên quan vào code/database và không tự giải quyết các bất đồng còn lại.

| Mã                                 | Mâu thuẫn / điểm chưa đủ rõ                                                                                                                     | Việc cần chốt và tài liệu phải đồng bộ                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                  |
| ---------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| D01 — đã chốt, tài liệu đã đồng bộ | Quy tắc cố định 10 ghế / 10 phút / 15 phút trước đây khác SRS ID-22/QD58–59.                                                                    | Quyết định chủ dự án 16/11/2026: `max_seats`, `m_seat_holds`, `m_movie_gap` dùng chung toàn hệ thống, khởi tạo 10 ghế / 10 phút / 15 phút. Booking chốt limit/duration khi server tạo hold thành công; Showtime chốt buffer lúc tạo. Chỉ bản ghi mới dùng config mới; bản ghi cũ giữ nguyên kể cả retry/reload hoặc sửa suất. Xem [ADR 0008](../adr/0008-versioned-booking-scheduling-settings.md) và [CFG-01–16](../../tests/test-cases/booking-scheduling-settings.md). Lần này chỉ đồng bộ tài liệu; API/UI/database vẫn chờ G1. `m_refund` và miền giá trị sau đó đã chốt tại ADR 0016 (D09).                                                                                                                                                                       |
| D02 — đã chốt, tài liệu đã đồng bộ | Quy tắc cấm hủy mua thành công và quyết định hoãn 24/10 khác SRS ID-21.                                                                         | Quyết định chủ dự án 16/11/2026: Customer được yêu cầu hoàn toàn bộ/một phần Booking của mình; backend kiểm tra, Admin duyệt/từ chối yêu cầu Customer, không chủ động hủy tùy ý. Gửi/duyệt chưa đồng nghĩa hoàn tất. Payment reversal do late SUCCESS không đáp ứng ghế là luồng riêng. Xem [ADR 0009](../adr/0009-customer-refund-approval.md), [REF-01–12](../../tests/test-cases/customer-refunds.md). API/UI/database chờ G9; D05/D06/D09 và email hoàn/hủy chưa được chốt mới bởi D02.                                                                                                                                                                                                                                                                             |
| D03 — đã chốt, tài liệu đã đồng bộ | Quy tắc bắt buộc Customer/external provider và SQL chỉ nhận suất tương lai chưa hỗ trợ SRS ID-20/UC-27.                                         | Quyết định chủ dự án 17/11/2026: Staff bán tại quầy cho khách không account, tiền mặt do Staff xác nhận/chuyển khoản do backend kiểm chứng; lưu riêng buyer/channel/Staff. Admin gán mỗi Staff một Cinema. Chỉ tạo Counter Booking trong cửa sổ check-in Cinema, gồm hai biên và thời gian sau start; in/in lại và check-in cả nhóm riêng. Xem [ADR 0010](../adr/0010-counter-bookings-cash-and-staff-cinema.md), [CTR-01–16](../../tests/test-cases/counter-bookings.md). G8 chưa triển khai; không tự mở refund cho khách vãng lai/tiền mặt.                                                                                                                                                                                                                          |
| D04 — đã chốt, tài liệu đã đồng bộ | SRS QD13/UC-09 chỉ cho Customer sửa hồ sơ, code/test cho cả Admin/Staff; quyết định 25/10 cho Admin reset khác phạm vi Customer của BM04/UC-07. | Quyết định chủ dự án 17/11/2026: chỉ Customer tự sửa hồ sơ và dùng Forgot password; bỏ ngoại lệ Admin, Staff cũng không reset. Backend chặn sửa profile và kiểm tra role ở cả request/redemption, gồm token Admin đã cấp trước; UI bỏ Edit profile/form của Admin/Staff. Giữ bảo vệ reset/Google Customer. Xem [ADR 0011](../adr/0011-customer-profile-and-password-reset-roles.md), [IAR-01–12](../../tests/test-cases/identity-role-boundaries.md). G2 code/UI/test vẫn chưa triển khai.                                                                                                                                                                                                                                                                              |
| D05 — đã chốt, tài liệu đã đồng bộ | QD56 “sau Admin duyệt” cần làm rõ so với UC-18 cập nhật ghế sau verified refund completion.                                                     | Quyết định chủ dự án 17/11/2026: chỉ release sau approval + backend xác minh refund thành công; completion/accounting, thu hồi quyền tương ứng trên vé cũ và release commit nhất quán. Lỗi/timeout/UNKNOWN giữ BOOKED/block/reserved budget, đối soát cùng operation, không gửi lệnh hoàn trùng. Chỉ gỡ block/reservation khi từ chối trước dispatch hoặc đóng thất bại với bằng chứng chưa hoàn và không còn lệnh có thể thành công; ghế vẫn BOOKED thuộc người mua. Xem [ADR 0012](../adr/0012-refund-completion-seat-release.md), [RSL-01–12](../../tests/test-cases/refund-seat-release.md). G9 chưa triển khai; D06 sau đó chốt tại ADR 0013, D09 sau đó đã chốt tại ADR 0016.                                                                                     |
| D06 — đã chốt, tài liệu đã đồng bộ | Booking chưa dùng cần phân biệt yêu cầu mới với request trước entry; N-A không đủ khi có refund/block.                                          | Quyết định chủ dự án 17/11/2026: không nhận yêu cầu mới sau first admission; request hợp lệ trước đó tiếp tục, phần không block vẫn vào. Staff ghi count, không mapping ghế đã vào. E=N-A-R-B (N mua gốc, A thực vào, R ghế đã hoàn thành công, B ghế block chưa kết luận), thực thi nguyên tử/nonnegative. E=0 do B>0 là chờ hoàn, không USED; gỡ block an toàn khôi phục lượt trong window cũ. Xem [ADR 0013](../adr/0013-refund-admission-eligibility-and-counts.md), [RAD-01–16](../../tests/test-cases/refund-admission-rights.md). G7/G9 chưa triển khai; D09 sau đó đã chốt tại ADR 0016.                                                                                                                                                                        |
| D07 — đã chốt, tài liệu đã đồng bộ | SRS mâu thuẫn phạm vi báo cáo; BM23 B chưa có nguồn bán đồ ăn thật; demo checkout cộng extras/fee.                                              | Quyết định chủ dự án 17/11/2026: BM22/BM23 trong phạm vi, không mở kho/tính lương/kế toán đầy đủ. Admin nhập B từ chứng từ ngoài theo rạp/kỳ, có nguồn/ngày/người ghi nhận; chi phí manual, thiếu input không mặc định 0 để chốt lợi nhuận. Luồng mua thật chỉ thu giá ghế snapshot, không service fee/demo extras; hoàn theo ghế lịch sử, không phát sinh hoàn phí/đồ ăn ngoài. Xem [ADR 0014](../adr/0014-reporting-scope-and-price-sources.md), [RPS-01–12](../../tests/test-cases/reporting-price-sources.md). Code chưa triển khai, D08 đã chốt tại ADR 0015 về cơ sở ghi nhận/kỳ/chốt báo cáo.                                                                                                                                                                    |
| D08 — đã chốt, tài liệu đã đồng bộ | QD61 cần quyết định ngày provider so với xác minh, hoàn khác kỳ và chốt bất biến.                                                               | Chủ dự án 17/11/2026: BM22 theo ngày giao dịch provider đã kiểm chứng (cash theo server xác nhận thu), BM23 A thu vé trừ hoàn thành công theo tháng Showtime; B thuần/chi phí theo tháng phát sinh. Giờ Việt Nam, VND gốc, loại Sandbox/Test Mode/fake/demo. Chỉ Admin chốt tháng đã kết thúc, đủ dữ liệu, không còn khoản liên quan chưa rõ; snapshot/cutoff/version bất biến. Late event về kỳ gốc nếu còn mở, nếu đã chốt thì điều chỉnh một lần có tham chiếu ở kỳ mở tiếp theo. Phim xem nhiều theo số người thực vào từ check-in ACCEPTED. [ADR 0015](../adr/0015-reporting-recognition-and-closing.md), [REP-01–20](../../tests/test-cases/reporting-recognition-and-closing.md), tất cả Not Run; G10 chưa triển khai.                                           |
| D09 — đã chốt, tài liệu đã đồng bộ | QD59 chưa rõ miền giá trị; thiếu policy/version hoàn, mốc lịch sử và cách hiểu URL §5.1.                                                        | Chủ dự án 17/11/2026: bốn thông số là số nguyên dương, chưa đặt trần nghiệp vụ; khởi tạo 10/10/15/180. m_refund chốt lúc tạo hold; Booking cũ thiếu snapshot chuyển tiếp 180 phút một lần có dấu vết migration, không ghi đè snapshot thật. Chỉ nhận yêu cầu mới trước Showtime−m_refund, đúng hạn từ chối; yêu cầu cũ tiếp tục. Lịch sử 30×24h từ giờ bắt đầu Showtime, gồm biên; upcoming/open check-in luôn hiện, không xóa. URL là trang con /admin và /staff, không alias gốc. [ADR 0016](../adr/0016-settings-refund-cutoff-history-and-routes.md), [SRH-01–18](../../tests/test-cases/settings-refund-history-and-routes.md), tất cả Not Run; chưa triển khai G1/G7/G8/G9.                                                                                       |
| D10 — đã chốt, tài liệu đã đồng bộ | DI-03 thiếu mốc truy xuất, kho dài hạn, thời hạn giữ và mục tiêu phục hồi.                                                                      | Chủ dự án 17/11/2026: cả hoạt động cuối và lần truy xuất chi tiết/export có chủ đích cuối quá 1 năm lịch, đúng biên chưa chuyển; loại tương lai/active/chưa kết luận. Gói mã hóa ngoài DB, giữ index, chỉ gỡ chi tiết sau kiểm chứng/khôi phục riêng và recheck race, giữ FK/master/lịch sử. Kho dài hạn không tự xóa. Backup tuần, RPO 7 ngày/RTO 24 giờ; giữ 8 bản tuần/12 bản tháng, không bật backup ngày, chỉ xoay sau bản mới verified. Admin yêu cầu người vận hành do chủ dự án chỉ định lấy chi tiết read-only ≤24h. [ADR 0017](../adr/0017-backup-and-long-term-transaction-retention.md), [runbook](../setup/backup-and-long-term-retention.md), [BTR-01–20](../../tests/test-cases/backup-and-long-term-retention.md), tất cả Not Run; G11 chưa triển khai. |

## 4. Ma trận toàn bộ yêu cầu chức năng SRS

Mã `ID-xx` dưới đây là mã **SRS**, không phải mã backlog cũ. Ví dụ SRS ID-06 tương ứng CAT-01/CAT-03, SRS ID-13 tương ứng BKG-03. Khi sửa traceability phải ghi namespace để tránh nhầm.

| SRS / BM / QD                   | UC            | Module / trạng thái                                               | Khoảng thiếu, bằng chứng và gói việc                                                                                               |
| ------------------------------- | ------------- | ----------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------- |
| ID-01 / BM01–02 / QD01–04       | 01–03,05      | Identity — Có nền tảng                                            | E01; hồi quy đăng ký, mail rollback, code 6 số/10 phút/5 lần sai/resend 60 giây và Google verified. G2.                            |
| ID-02 / BM03 / QD05–07          | 04–06,08      | Identity — Một phần                                               | E01/E03; thêm link Google từ Profile, giữ server state/nonce/sub; bảo toàn login/logout/remember me. G2.                           |
| ID-03 / BM04 / QD10–12          | 07            | Identity — Có nền tảng                                            | E01; hồi quy token một lần/30 phút, email hiện hành, Google first password và session revocation; xử lý D04. G2.                   |
| ID-04 / BM03,09–12,18 / QD08–09 | Các UC bảo vệ | Identity + mọi module — Một phần                                  | E01/E08; mở rộng bảo vệ endpoint mới, không chỉ UI; tách quyền Customer/Admin/Staff và CSRF. G2–G9.                                |
| ID-05 / BM05–06 / QD13–15       | 09–10         | Identity — Khác SRS/Một phần                                      | E02/E03; cấm sửa profile Admin/Staff theo SRS, thêm verify email mới, preserve ID/provider/history. G2; D04.                       |
| ID-06 / BM07 / QD16–18          | 19            | Catalog — Một phần                                                | E04; thêm edit/archive và Scheduling validation; giữ upload/list/create. G3.                                                       |
| ID-07 / BM08 / QD19–20          | 11            | Catalog — Một phần                                                | E05; thay demo bằng public active catalog/search/filter/details; location availability suy từ Showtime. G3.                        |
| ID-08 / BM09 / QD21–22          | 20            | Venue — Một phần                                                  | E08; có bảng/read contract, thiếu quản lý; bắt buộc hierarchy và cửa sổ riêng từng rạp. G3.                                        |
| ID-09 / BM10 / QD23–24          | 21            | Venue — Một phần                                                  | E08; SQL có lock layout, thiếu API/UI gán mẫu. Khóa vĩnh viễn sau lần dùng đầu kể cả xóa suất. G3.                                 |
| ID-10 / BM11 / QD25–27          | 22            | Scheduling — Một phần/Khác SRS                                    | E09/E11; API/UI create/edit/remove, buffer snapshot, chặn mutation khi confirmed/HELD/PENDING. G1/G4.                              |
| ID-11 / BM12 / QD28–29          | 12            | Scheduling + Booking — Một phần                                   | E05/E08; đọc suất/khả dụng thật; toàn BOOKED là Sold Out, toàn HELD là tạm hết chỗ. G4/G5.                                         |
| ID-12 / BM13 / QD30–31          | 13            | Booking — Một phần                                                | E06; layout/state/limit server, restore hold của mình, bỏ chọn khi đạt max. G5.                                                    |
| ID-13 / BM14 / QD32–34          | 13,27         | Booking — Thiếu luồng thật                                        | E06/E08/E09; acquire all-or-nothing, deadline server, expiry worker, release tường minh, FAILED giữ ghế. G5.                       |
| ID-14 / BM14 / QD35             | 13,27         | Booking — Thiếu luồng thật                                        | E08; atomic acquire và phản hồi bên thua; DB constraints chỉ là nền tảng. G5.                                                      |
| ID-15 / BM15 / QD36–38          | 14            | Payment — Thiếu luồng thật                                        | E07/E08; fake/SePay/PayPal Sandbox, single active Attempt, retry/key/immutable quote. G6.                                          |
| ID-16 / BM16 / QD39–42          | 15            | Payment — Thiếu luồng thật                                        | E07/E08; authenticated webhook/query, timeout, late success/reversal, event audit. G6.                                             |
| ID-17 / BM17 / QD43–44          | 15–16,27      | Tickets — Một phần                                                | E10/E13; có reader/QR recovery, thiếu issuance, cash path, print/reprint. G6/G7/G8.                                                |
| ID-18 / BM17 / QD45             | 16            | Tickets — Có nền tảng                                             | E13; ownership/QR/upcoming/history đã có, bổ sung integration qua issuance thật và áp dụng mốc Showtime.start+30×24h theo D09. G7. |
| ID-19 / BM18 / QD46–51          | 26–27         | Ticket Validation — Một phần                                      | E14; nối SQL/API/UI preview/confirm/nhóm/retry, chặn vé chưa paid; bổ sung refund BLOCK theo D06. G7/G9.                           |
| ID-20 / BM19 / QD52–53          | 27            | Booking + Payment + Tickets + Validation — Thiếu/SQL không hỗ trợ | E10; walk-in buyer, cash receipt, print/reprint, quyền Staff theo rạp, confirm nhóm riêng. G8; D03.                                |
| ID-21 / BM20 / QD54–57          | 17–18         | Booking + Payment + Tickets — Thiếu/SQL không hỗ trợ              | E10/E12; request/approval/partial/full/refund budget/BLOCK, provider resolution, cập nhật vé và ghế. G9; D02/D05/D06.              |
| ID-22 / BM21 / QD58–59          | 23            | Chủ sở hữu cấu hình cần ghi trong design — Thiếu/Khác SRS         | E09; versioned settings và snapshot cả bốn giá trị, form Admin, audit. G1; D01/D09.                                                |
| ID-23 / BM22–23 / QD60–68       | 24–25         | Reporting composition + module nguồn — Một phần                   | E15; nâng dashboard thành báo cáo có nguồn thu/hoàn/chi phí, bộ lọc, chốt tháng, snapshot/version/Excel. G10; D07/D08.             |

## 5. Các gói triển khai và tiêu chí nghiệm thu

Các mã G0–G11 là work package của kế hoạch, không thêm mã yêu cầu SRS. Mỗi gói phải có API contract, validation, lỗi, quyền, migration nếu cần, UI, test case, automation và traceability. Không đóng gói chỉ vì hoàn thành giao diện.

### G0 — Đồng bộ baseline và thiết kế liên module — P0

- [x] Ghi nhận SRS 2.0/Use Case 2.0 là baseline mục tiêu; D01–D10 đã chốt ở mức tài liệu tại ADR 0008–0017.
- [x] Đồng bộ AGENTS/requirements/design/ADR cho các quyết định D01–D10; giữ quyết định chưa bị thay thế, ví dụ Google và bảo mật poster. Chưa triển khai code/DB/hạ tầng cho các thay đổi này.
- [x] Chốt ownership cho settings, reporting, refund orchestration và walk-in; các module trao đổi qua application contract. [ADR 0018](../adr/0018-g0-application-contract-ownership.md) và [thiết kế](../design/g0-application-contracts.md) ghi trách nhiệm/transaction; không tạo microservice hoặc đưa logic vào `shared`.
- [x] Lập [OpenAPI 50 operation thiết kế](../api/g0-openapi.json) dưới `/api/v1/`, có auth/CSRF, error code, request ID/idempotency, clock và pagination. [Quy ước/gate](../design/g0-http-contracts.md) phân biệt endpoint mới/chỉnh contract, chưa triển khai. Schema validator độc lập đã pass; provider/retention gate vẫn thuộc G6/G9/G11.
- [x] Kiểm tra schema/version thực tế trước migration; migration mới phải kế tiếp sau V5, không viết lại/replay migration đã áp dụng. [Biên bản G0](../database/g0-migration-readiness.md): live đọc-only khớp bundled migration, 42 bảng/RLS; 6 kiểm tra backup/backfill/rollback trên DB PostgreSQL cô lập pass. G0 không cần delta schema nên chưa tạo V6; native restore/concurrency và backup vận hành vẫn là gate trước triển khai/G11.

Cập nhật G0 18/11/2026: hoàn tất baseline/thiết kế/chuẩn bị theo [báo cáo](../reports/g0-completion-2026-11-18.md), có [mapping SRS → contract → case](../../tests/traceability/g0-contract-mapping.md). Chủ dự án chốt thêm bộ lọc BM22 CASH/BANK_TRANSFER/CARD/ALL và chính sách đổi email tại ADR 0019. Không đánh dấu G1–G11 xong; acceptance API/UI/provider và các suite Not Run chưa có kết quả mới.

Nghiệm thu: mỗi D có quyết định hoặc phạm vi còn blocked rõ ràng; các gói độc lập vẫn tiếp tục được. Có mapping SRS ID/BM/QD/UC → contract → test case.

### G1 — Cấu hình có phiên bản và gỡ hằng số ở DB/UI — P0

Phụ thuộc: D01/D09 đã chốt tại ADR 0008/0016. Triển khai G1 ngày 19/11/2026 theo yêu cầu chủ dự án, gồm API/UI cấu hình, hợp đồng BookingSettings, tích hợp SQL đã cài và V6 bổ sung. Xem [thiết kế](../design/booking-settings.md), [báo cáo](../reports/g1-implementation.md) và [traceability](../../tests/traceability/g1-settings.md). CFG/SRH có bằng chứng theo từng lớp; các hành trình tạo suất/hold/payment/check-in/refund đầy đủ còn phụ thuộc G4–G9, không coi cả hai bộ case đã Pass.

- [x] Lưu phiên bản cấu hình `max_seats`, `m_seat_holds`, `m_movie_gap`, `m_refund`, effective time, Admin, thời điểm sửa. Số nguyên dương, không trần nghiệp vụ; khởi tạo 10/10/15/180. Chốt miền biểu diễn kỹ thuật thống nhất API/UI/DB và phép tính thời gian có kiểm tra overflow; không làm tròn/cắt/clamp hoặc ghi một phần.
- [x] Chốt phiên bản và giá trị áp dụng trên Booking/Showtime lúc tạo. Cập nhật sau đó không đổi giới hạn/deadline/buffer/quyền refund đã chốt của bản ghi cũ. Đọc config và tạo nghiệp vụ phải nhất quán khi Admin sửa đồng thời.
- [x] Migration cho CHECK, trigger và hàm liên quan, không chỉ thay `booking-limits.ts`. Backfill 10 ghế/10 phút/15 phút theo quy tắc lịch sử. Booking thiếu refund snapshot nhận policy chuyển tiếp 180 phút một lần, có version/nguồn migration, không giả là chính sách lịch sử và không ghi đè snapshot đã có; rerun không lấy global mới áp ngược.
- [x] Soát các giới hạn admitted_count, requested_count, thông báo lỗi `1-10`, consistency trigger và UI validation. Giới hạn check-in dựa quyền mua còn lại của Ticket, không dựa config toàn cục mới.
- [x] Form /admin/settings hiển thị bốn cấu hình hiện tại, lưu có CSRF, audit và xử lý cập nhật đồng thời; giữ layout Admin và không alias /setting.

Nghiệm thu: tạo Booking/Showtime trước và sau đổi config cho kết quả khác đúng phiên bản; refresh/retry không đổi deadline cũ; config sai không ghi một phần; Customer/Staff không sửa config. Cửa sổ check-in vẫn thuộc từng Cinema, không nhập chung vào config toàn cục.

### G2 — Hoàn thiện Identity/Profile theo SRS — P1

Ngày 04/12/2026, chủ dự án bổ sung đổi mật khẩu trong dashboard cho Admin/Staff
với mật khẩu hiện tại và cấp lại mật khẩu Staff từ Admin Users. Forgot password
công khai vẫn dành cho Customer. Xem [ADR 0023](../adr/0023-workspace-password-management.md).

Tiến độ 25/11/2026: G2.1–G2.7 đã có commit riêng; G2.8 bổ sung hồi quy cạnh tranh,
biên reset, UI lỗi/retry và trình duyệt với backend thật. Xem
[báo cáo G2](../reports/g2-implementation.md) và
[traceability theo lớp](../../tests/traceability/g2-identity.md).
Các ghi chú 19/11 bên dưới là lịch sử; không dùng nhãn Not Run cũ thay cho kết quả
mới đã ghi rõ phạm vi. Triển khai V6/V7 live và smoke Google/mail/proxy thật vẫn
chưa chạy; không suy ra toàn bộ biến thể IAR/ECH đã Pass.

Phụ thuộc: D04 đã chốt tại ADR 0011 ngày 17/11/2026; đổi email không cần chờ Payment. Đang triển khai một phần ranh giới Identity theo xác nhận chủ dự án 19/11/2026: **Admin/Staff dùng tài khoản được cấp, đăng nhập bằng mật khẩu; không dùng Forgot password, xác minh email qua đăng ký công khai, đăng ký/đăng nhập/liên kết Google.** Google và các luồng self-service này chỉ dành cho Customer đủ điều kiện. Xem [báo cáo sửa ranh giới role](../reports/identity-role-boundaries-2026-11-19.md). Không coi G2 hoặc toàn bộ IAR-01–12 đã hoàn tất.

- [x] Chỉ Customer cập nhật profile theo QD13, chặn tại application/server; bỏ Edit profile cho Admin/Staff và sửa ACC-03/11/12 cùng tài liệu account. Giữ account ID/role/email không thể bị mass assignment.
- [x] Thêm action link Google cho Customer đã đăng nhập trong Profile, dùng backend flow hiện có; hiển thị thành công/lỗi/hủy, subject đã thuộc người khác, email mismatch, state hết hạn. Không ghép email tự động.
- [x] Chặn Google cho Admin/Staff tại backend cả đăng nhập qua liên kết cũ, liên kết mới và email Google trùng tài khoản được cấp. Email trùng Admin/Staff phải bị từ chối, không trả lời mời liên kết; không tạo account/link/token/session mới. Google return URL chỉ thuộc luồng Customer, không thêm workspace Admin/Staff. UI không cung cấp action Google cho Admin/Staff; hồi quy đăng nhập mật khẩu và Customer Google/link vẫn hoạt động.
- [x] Chốt role Customer khi confirm/resend challenge xác minh đăng ký; challenge gắn Admin/Staff không được gửi mã, kích hoạt hay thay đổi tài khoản. Giữ public endpoint trước đăng nhập, CSRF và kiểm tra target account/challenge/token tại service; `permitAll` không cấp quyền reset/xác minh cho mọi role. Allowlist dùng đúng POST confirm/resend, không wildcard cho mọi endpoint email-verification; đổi email dùng contract riêng của Customer, không mở rộng quyền cho Admin/Staff.
- [x] Thêm request/confirm/resend đổi email theo BM06/UC-10; [ADR 0019](../adr/0019-email-change-verification-and-session-policy.md) chốt mã 6 số/10 phút/5 lần sai, resend sau 60 giây. Challenge có mục đích/email đích/principal, hash bằng chứng; tái kiểm tra uniqueness nguyên tử; giữ/cập nhật phiên hiện tại, thu hồi phiên khác và token reset cũ sau đổi. ECH-01–12 vẫn Not Run.
- [x] Email cũ hoạt động đến khi verify thành công; sau verify đổi nguyên tử, giữ Google link, Customer ID, Booking/Ticket, refresh identity và xử lý session/token reset cũ theo policy.
- [x] Theo quyết định D04, thu hẹp `canResetPassword` còn Customer đủ điều kiện; không tạo token/mail cho Admin/Staff, chặn redemption gồm token Admin cũ. Đổi test Admin reset-success sang denial ở unit/integration, giữ kiểm chứng Customer/Google first-password và session revocation. Không thêm endpoint quản trị mật khẩu hoặc thay role/verification để lách chính sách.
      Tiến độ 19/11: guard service và test đã sửa; 19 test reset, 2 test verification role, 6 test Google role, 8 test Google return URL và 38 ca Identity integration trên DB riêng đã Pass. API/DB kiểm tra Admin/Staff không nhận token/mail mới, token cũ bị từ chối và password/account giữ nguyên. UI/E2E cho ranh giới role và các phần G2 khác còn chưa nghiệm thu; chưa đánh dấu toàn bộ mục này hoàn tất.
- [x] Hồi quy Identity đã có; không viết lại đăng ký/OIDC/reset chỉ vì SRS đổi mã. Giữ token một lần/30 phút/current verified email, BCrypt và session protection của Customer. Bằng chứng và giới hạn G2.8 nằm trong báo cáo/traceability ở trên; các mục G2.1–G2.7 chưa đánh dấu nghiệm thu toàn bộ biến thể chỉ từ lần hồi quy này.

Nghiệm thu: sai/hết hạn/gửi mail lỗi không đổi email; hai người tranh email mới chỉ một thành công; reset dùng email hiện hành, token email cũ không đổi password; chỉ Customer sửa profile/reset, Admin/Staff bị chặn cả request lẫn redemption, không có edit UI; Google chỉ tạo/đăng nhập/liên kết Customer, link giữ cùng ID; email trùng hoặc provider link cũ của Admin/Staff không cấp session/quyền hay mời liên kết. Admin/Staff đăng nhập mật khẩu vẫn dùng workspace hợp lệ. Chạy JUnit/security/DB integration và TestCafe với OIDC/mail fixture; tách Pass/Fail/Blocked/Not Run theo từng lớp.

### G3 — Catalog và Venue dùng dữ liệu thật — P1

- [x] Bổ sung edit/archive Movie, kiểm tra duration với Scheduling và archive không còn suất tương lai. Lưu snapshot lịch sử; không xóa phim làm mất vé cũ.
- [x] Public API active catalog/search/genre/details; thay dữ liệu demo trên discovery/list/details bằng API. Phim mới từ Admin xuất hiện đúng, archived bị loại khỏi active, unknown ID trả 404.
- [x] Admin quản lý hierarchy Location/Cinema/Hall và assign layout định sẵn; kiểm tra Hall thuộc Cinema và Cinema thuộc Location; materialize ghế đúng template.
- [x] Mỗi Cinema có hai offset check-in không âm bắt buộc; không có fallback toàn cục. Khóa layout vĩnh viễn sau Showtime đầu tiên, gồm draft/removed, cả ở server và persistence.

Nghiệm thu: tạo phim rồi đọc qua catalog thật; edit invalid không ghi; archive có suất tương lai bị chặn; vé cũ còn nguyên thông tin; không thể đổi layout sau khi xóa suất cuối; Customer/Staff bị từ chối API Admin. TestCafe Admin → catalog qua backend thật, không dùng mock làm bằng chứng tích hợp.

Đã triển khai và kiểm thử cô lập ngày 28/11/2026: [báo cáo G3](../reports/g3-implementation.md),
[contract](../design/g3-catalog-venue.md), [traceability](../../tests/traceability/g3-catalog-venue.md).
37 kiểm tra tập trung (20 native HTTP/DB/concurrency), 3 TestCafe backend thật đều Pass;
hồi quy 166 unit/security, 30 UI mock và 59 SQL cũng Pass. V8 giữ nguyên fingerprint
43 bảng khi nâng DB test có dữ liệu; chưa triển khai live trong gói này. G4–G11 vẫn riêng.

### G4 — Scheduling và tra cứu suất thật — P0/P1

Phụ thuộc: G1/G3.

- [x] Create/edit/remove Showtime đủ Movie/hierarchy/start timezone/giá dương; lưu buffer theo phiên bản, không hồi tố config.
- [x] Chống chồng lịch cùng Hall ở DB lẫn application; trả thông tin xung đột. Hall khác được trùng giờ.
- [x] Khóa và kiểm tra confirmed Booking, HELD còn hiệu lực, Payment PENDING qua contract trước edit/remove theo QD27. Thiết kế transaction tránh race tạo hold/payment sau kiểm tra nhưng trước sửa suất. Không chỉ sửa nhánh DELETE của SQL. Bằng chứng: [G4 implementation](../reports/g4-implementation.md), ADR 0020, V10–V11.
- [x] Public query theo phim/Location/Cinema/ngày, dùng Showtime ID thật; availability nguồn Booking. Toàn BOOKED mới Sold Out; toàn HELD hiển thị tạm hết chỗ. Không thêm cờ “phim tại Location”. Bằng chứng: [G4 implementation](../reports/g4-implementation.md), G4-08/09; thao tác giữ ghế thuộc G5.

Nghiệm thu: buffer mẫu 15 phút, phim 120 phút lúc 19:00: 21:14 bị chặn, 21:15 được; dùng giá trị khác sau cập nhật config; concurrent create cùng Hall không vượt constraint; remove/edit bị chặn khi có bất kỳ điều kiện QD27. Phim ARCHIVED không tạo/reactivate suất mới.

### G5 — Booking, atomic hold và timeout — P0

Phụ thuộc: G1/G3/G4 và Identity.

Bàn giao G5 28/11/2026: [runtime contract](../design/g5-booking.md), [11 kiểm thử native/API, 4 TestCafe G5 và đối soát DB](../reports/g5-implementation.md), [traceability](../../tests/traceability/g5-booking.md). Năm ý được commit riêng. Không đổi migration/live DB; CREATED/PENDING/UNKNOWN còn được bảo vệ để G6 query/cancel/đối soát provider, chưa tuyên bố tích hợp thanh toán hoàn tất.

- [x] API seat map/availability từ Hall/Showtime thật; restore hold còn hiệu lực của principal, phân biệt available/held/booked/selected. Không tin seats/price trong URL.
- [x] Confirm tạo Booking và chiếm tất cả ghế trong một transaction, lock theo thứ tự ổn định hoặc conditional update; reject duplicate/ngoài Hall/quá limit/ghế không available; rollback toàn bộ nếu một ghế xung đột.
- [x] Deadline lấy giờ server + snapshot hold duration; response gồm Booking ID, serverTime, deadline, giá chốt và config áp dụng. Client chỉ hiển thị đếm ngược.
- [x] Worker giải phóng hold, có retry/restart recovery; phối hợp Payment khi PENDING/UNKNOWN, không gọi provider trong transaction dài. Kết thúc booking tường minh dùng API có ownership/idempotency; browser close không phải cơ chế duy nhất.
- [x] FAILED giữ deadline/ghế; retry không tạo Booking mới. Frontend xử lý 401, conflict, timeout, network loss và phục hồi bằng Booking ID.

Nghiệm thu: A/B tranh E5 chỉ một thành công; bộ nhiều ghế có một ghế xung đột không bị giữ dở; max+1 bị chặn ở UI/server nhưng vẫn deselect; reload giữ nguyên deadline; đóng browser vẫn hết hạn; worker chạy lặp an toàn. Kiểm chứng trạng thái DB cuối, không chỉ toast/UI.

### G6 — Payment, đối soát và phát hành Ticket — P0

Phụ thuộc: G5; Tickets issuance contract cần làm cùng transaction confirmation.

Bàn giao ứng dụng 30/11/2026: [runtime contract](../design/g6-payments.md),
[báo cáo kiểm chứng](../reports/g6-implementation.md), [traceability](../../tests/traceability/g6-payments.md).
Các dấu hoàn tất dưới đây là code và kiểm thử trong phạm vi fake + SePay hiện tại,
không phải nghiệm thu toàn bộ provider/live. Chủ dự án yêu cầu **chưa làm PayPal**
và **không cần thử webhook SePay localhost**; PayPal chỉ còn scaffold bị chặn bởi
cấu hình, chưa nghiệm thu. SePay đã pass một giao dịch Test Mode nhận diện mã,
chưa có bằng chứng toàn luồng webhook → Booking → Ticket. V6–V13 đã rollout
Supabase trong migration 20261130093955 sau backup/restore/rollback rehearsal;
xem [deployment record](../database/supabase-deployment-2026-11-30.md).

- [x] Provider contract create/query/cancel/refund theo capability; fake có kiểm thử deterministic, SePay TEST có adapter và smoke nhận diện mã. Cấu hình server quyết định provider/environment, không nhận môi trường live tùy ý từ client. PayPal Sandbox và capability SePay cancel/refund chưa được nghiệm thu, theo phạm vi/gate trên.
- [x] Attempt bất biến về quote/reference/key, tối đa một active; Pay lặp trả Attempt cũ, FAILED retry tạo Attempt mới trên cùng Booking/deadline; xử lý mất response và request đồng thời.
- [x] Webhook/status verification theo provider, Booking/Attempt/order/capture/amount/currency/environment/state và dedup/replay. Booking VND và provider quote giữ riêng; browser không cấp tỷ giá. Webhook chỉ kích hoạt query độc lập; fake có kiểm chứng thực thi, smoke provider giữ gate riêng.
- [x] SUCCESS hợp lệ: event verified + Attempt inactive + Booking CONFIRMED + toàn ghế BOOKED + đúng một Ticket/QR commit nhất quán. Tạo QR ngẫu nhiên, lưu hash/ciphertext/key version bằng cơ chế có sẵn; snapshot đủ dữ liệu QD44.
- [x] FAILED giữ hold; CANCELLED release theo trạng thái authoritative; UNKNOWN query; PENDING theo dõi/timeout/query/cancel và release khi phù hợp. Chưa capture không tạo refund. Attempt đã inactive sau timeout không bị query UNKNOWN kích hoạt lại.
- [x] Late SUCCESS: acquire lại toàn bộ chỉ nếu AVAILABLE; có ghế BOOKED hoặc HELD của người khác không chiếm; tạo resolution/reversal có audit theo capability, không bỏ callback. UNKNOWN reversal giữ đang xử lý, không gửi lệnh mới mù quáng.
- [x] Checkout thật dùng phương thức đúng cấu hình và QR Attempt server, trạng thái có thể retry; hosted-checkout thẻ giữ scaffold/gate PayPal nêu trên. Theo D07/ADR 0014, tổng thật chỉ gồm giá ghế snapshot, không demo extras/service fee; cả UI và server loại các khoản này, không tin browser total. Doanh thu đồ ăn ngoài là input báo cáo, không checkout charge. Demo tách riêng không có quyền tạo giao dịch.

Nghiệm thu: Pay/callback lặp không nhân charge/Attempt active/Ticket; callback giả/sai tiền/currency/reference không xác nhận; test tất cả outcome và expiry race; fake tái lập được. Sandbox smoke tách khỏi kiểm thử deterministic; không tuyên bố SePay có refund API khi chưa xác minh capability thực tế.

### G7 — My Tickets và Staff check-in online — P0/P1

Phụ thuộc: G6, Venue/Scheduling contracts.

G7 application delivery uses V4 admission rights and a subsequent V14 migration
for receipt replay. See the [runtime contract](../design/g7-ticket-validation.md)
and [verification](../../tests/traceability/g7-ticket-validation.md).

- [x] Kiểm thử My Tickets qua issuance thật; mọi upcoming/open check-in còn hiển thị bất kể tuổi mua. Sau đóng check-in, lịch sử đến Showtime.start+30×24h inclusive, sau đó chỉ ẩn, không xóa; bỏ lọc issuedAt hiện tại. Giữ QR gốc/historical snapshot, dùng server time; visibility không cấp quyền vào.
- [x] Staff route guard, dashboard, chọn suất, nhập/quét QR preview chỉ đọc; xác nhận group count bằng request ID, staff ID và thời gian từ server.
- [x] Application contract Tickets cập nhật count, Ticket Validation lưu audit nhất quán; có thể tái sử dụng `check_in_ticket` tại persistence boundary. API không truyền raw staff ID tùy ý từ browser.
- [x] Trả valid/partial/fully-used/invalid/wrong-showtime/early/late rõ ràng. Mỗi nhóm mới kiểm tra cửa sổ từng rạp, hai biên inclusive; retry trả kết quả gốc, đổi payload cùng key bị từ chối.
- [x] Kiểm tra Booking thanh toán hợp lệ và giới hạn purchased admissions ở mọi path. Chuẩn bị seam tích hợp refund BLOCK, không coi scan là check-in.

Nghiệm thu: toàn bộ VAL-01–18, gồm 5 ghế → 3 người → 2 người; excess/concurrent/retry không vượt 5; late group bị chặn nhưng replay cũ được trả gốc; ghế vẫn BOOKED sau check-in. Customer/Admin không có quyền Staff. Camera/đầu đọc theo phương án được chọn, không ràng buộc loại thiết bị chưa được chốt.

### G8 — Bán tại quầy, tiền mặt và in vé — P1

G8 application delivery builds on G5/G6/G7 and ADR 0010. V15 preserves Counter
Cinema and enforces cash completion and whole-group admission at the persistence
boundary. See the [runtime contract](../design/g8-counter-sales.md) and
[CTR evidence](../../tests/traceability/g8-counter-sales.md).

- [x] Buyer/channel model phân biệt ONLINE/COUNTER: online bắt buộc Customer; counter lưu thông tin khách vãng lai và Staff/rạp, không tạo account giả. Refactor các read contract/dashboard đang giả định customer_id luôn có.
- [x] Admin gán mỗi Staff một Cinema; kiểm tra phân công hiện hành ở backend cho tạo Booking/thu tiền mặt/đọc vé để in/in lại. Lưu nguyên lịch sử Staff/Cinema giao dịch khi phân công thay đổi.
- [x] Counter creation chỉ cho Showtime PUBLISHED trong cửa sổ check-in Cinema theo server time, gồm hai biên và khoảng sau start. Không dùng điều kiện online `starts_at > now()` để loại mọi suất counter đã bắt đầu; cũng không cho tạo counter trước mở/sau đóng. Admission luôn kiểm tra thời gian riêng.
- [x] Migrate constraint/trigger confirmation đang bắt buộc provider SUCCESS để nhận chứng từ CASH do Staff đúng quyền xác nhận; lưu receipt/reference/idempotency/audit, không giả cash thành callback của provider.
- [x] Staff chọn suất/ghế available, giữ atomic theo G5, giá server; chuyển khoản dùng G6. Chỉ bán nhóm đang có mặt, quá max tạo Booking riêng theo SRS.
- [x] Thanh toán hợp lệ phát đúng một Ticket/QR; trang in chứa mã vé, Booking, phim/rạp/phòng/suất/ghế/số lượng/giá/khách. Print/reprint cùng Ticket, không thêm charge/vé/admission.
- [x] Action confirm toàn bộ nhóm tách khỏi issuance/print theo UC-27; server kiểm tra lại suất/window/remaining, request ID và audit. Đã trả tiền nhưng ngoài window thì không tự ghi vào rạp.

Nghiệm thu: khách không account mua tiền mặt hoặc chuyển khoản, nhận cùng mô hình Ticket; tranh ghế với online chỉ một thắng; lặp cash-confirm/print/check-in không tăng hiệu ứng; Staff ngoài phạm vi rạp bị chặn; in lỗi có thể in lại, không mua lại.

### G9 — Refund toàn phần/một phần và Admin duyệt — P0 về tính nhất quán

Cập nhật 11/12/2026 theo quyết định chủ dự án: sau khi duyệt, Admin chuyển tiền bên ngoài ứng dụng và xác nhận bằng mã giao dịch và thời điểm thực tế. V20 ghi nhận hoàn tiền, thu hồi quyền vào rạp và trả ghế trong cùng giao dịch. Các yêu cầu từng ghi nhận thao tác provider cần đối chiếu giao dịch gốc. [ADR 0025](../adr/0025-manual-customer-refunds.md).

G9 application delivery uses the V4 rights and seat-transition rules and V16
for decision keys, dispatch evidence and quote allocation. Provider capability
and rollout limits are listed in the [runtime contract](../design/g9-customer-refunds.md)
and [verification](../../tests/traceability/g9-customer-refunds.md).

- [x] State machine request/approve/reject/provider pending/success/failure/unknown với reference, key, lý do, người duyệt và audit. Tên enum cụ thể là thiết kế mới; không coi trạng thái đề xuất là SRS đã chốt.
- [x] Admin chỉ xử lý yêu cầu Customer, không chủ động hủy/hoàn tùy ý Booking confirmed. Payment-required reversal không yêu cầu Customer gửi đơn hoặc Admin xét theo UC-18. Email hoàn/hủy vẫn deferred.
- [x] Request từ principal sở hữu Booking, xác nhận capture, chưa dùng/đúng điều kiện, tạo thành công khi server_now < Showtime.start−m_refund đã chốt; đúng hạn từ chối. Check/reserve nguyên tử; browser click không giữ quyền trước hạn. Request đã nhận hợp lệ tiếp tục sau hạn/Showtime và sau entry theo D06; retry không thành request mới. Một ghế chỉ full; partial là subset đúng, ít hơn toàn bộ.
- [x] Chặn ghế yêu cầu khỏi check-in nhưng chưa đưa AVAILABLE. Refund BLOCK là quyền sử dụng riêng, không tùy tiện thêm state vật lý trái AVAILABLE/HELD/BOOKED. Reject gỡ đúng block của request đó.
- [x] Giữ ngân sách hoàn nguyên tử: `đã thu - đã hoàn thành - đang dành cho request khác`; amount dương, không vượt; chống hai Admin/request/callback tranh cùng ghế hoặc cùng tiền. Thay unique reversal một lần/Attempt bằng mô hình nhiều request có chống trùng đúng cấp.
- [x] Provider action sau quyết định được ghi bền vững; đối soát timeout/UNKNOWN không gửi lệnh mới làm hoàn đôi. Không thông báo completed khi mới gửi yêu cầu. Manual resolution chỉ khi capability được xác định, có bằng chứng/audit.
- [x] Thực thi D05/ADR 0012: chỉ release khi approval + verified refund success; commit completion/accounting, thu hồi quyền tương ứng và release đúng ghế trong một transaction qua contracts. Giữ BOOKED/block/budget khi lỗi/chưa rõ; chỉ safe unsuccessful closure gỡ riêng block/reservation, không release ghế. Khôi phục lỗi DB dựa cùng provider operation, không hoàn lần nữa và không để callback cũ ảnh hưởng người mua sau.
- [x] Thực thi D06/ADR 0013: new-request check A=0 nguyên tử với first entry; request trước entry vẫn tiếp tục, retry trả request gốc. Dùng E=N-A-R-B qua contract cho mọi reader/preview/confirm, không đếm trùng B/R hoặc thêm admitted-seat mapping. Giữ N/history và A thực vào; phân biệt pending-zero, USED retained admissions và full refund. Cập nhật guards/status/MyTickets/check_in_ticket, UI và audit đồng bộ.
- [x] Giữ purchase snapshot/số tiền gốc, bổ sung entitlement/refund ledger để Ticket hiển thị quyền hiện hành mà không xóa lịch sử. G7/G9 phải hồi quy RAD/REF/RSL và VAL không-refund; D05 release vẫn nhất quán, không thay thế bằng sửa A/N để thỏa constraint cũ.

Nghiệm thu: không hoàn người khác/đã dùng/quá hạn; test chính xác cutoff sau khi chốt biên; một ghế không partial; overlapping requests không reserve quá tiền/ghế; refund/check-in race không vừa nhận người vừa hoàn quyền đó; reject khôi phục quyền đúng; callback lặp không hoàn/release hai lần. Kiểm tra full và nhiều partial tuần tự, lỗi provider và Admin thao tác đồng thời.

Sau G8, chủ dự án cho phép Admin tạo tài khoản Staff từ Users theo ID-04. Quyền
gán Cinema tiếp tục dùng luồng G8. Xem [ADR 0022](../adr/0022-admin-staff-provisioning.md).

### G10 — Báo cáo doanh thu/lợi nhuận và xuất Excel — P1

Phụ thuộc: nguồn thu G6/G8, refund G9 và admission G7 cho top phim. D07/D08 đã chốt tại ADR 0014/0015. Chỉ đồng bộ tài liệu; G10 chưa triển khai, RPS-01–12 và REP-01–20 còn Not Run. Không dùng SUM CONFIRMED làm thay thế nguồn thu/hoàn; không dùng số ghế bán làm số người thực vào.

- [x] BM22: bộ lọc từ/đến, Cinema hoặc toàn bộ; phương thức CASH/BANK_TRANSFER/CARD/ALL theo chủ dự án chốt 18/11/2026 tại ADR 0015. Không ngày tương lai hoặc trước ngày mở rạp đầu; cung cấp nguồn ngày mở rạp. Giữ loại trừ dữ liệu Sandbox/Test/fake/demo và không mở live card.
- [x] BM22 theo ngày giao dịch provider đã kiểm chứng; cash theo server xác nhận thu. Tách occurrence/verified/recognition period, giờ Việt Nam; thiếu ngày tin cậy phải đối soát. VND gốc, không quy đổi tỷ giá mới; loại Sandbox/Test Mode/fake/demo. Net có thể âm; count đếm Booking thu tiền duy nhất, average gross/count hoặc 0. Không cộng FAILED/PENDING/refund chưa xong, không mất khoản thu khi trạng thái Booking đổi.
- [x] BM23 tháng đã qua: A thu vé trừ hoàn thành công theo tháng Showtime; B thuần và chi phí theo tháng phát sinh. Admin nhập B/D/E/G1–G4 bằng VND có nguồn/ngày/người ghi nhận; chi phí manual không âm. Lưu input/history/completeness và kiểm tra quyền, không tạo Booking giả. Missing khác zero; không trừ hoàn đồ ăn hai lần trong B thuần. Tính C=A+B, F=C-D-E, G=G1+G2+G3+G4, I=F-G; không ép kết quả âm về 0.
- [x] Chỉ Admin chốt tháng đã kết thúc, đủ input và không có thu/hoàn/reversal liên quan chưa rõ. Snapshot nhất quán trước cạnh tranh, lưu filter/cutoff/version/source/actor/time, sau chốt không sửa. Late evidence về kỳ nguồn còn mở; kỳ nguồn đã chốt thì điều chỉnh một lần ở kỳ mở tiếp theo, có nguồn/kỳ gốc/lý do/người ghi nhận, không đếm nguồn và điều chỉnh trùng. G10 chốt contract hiển thị điều chỉnh tháng trên bộ lọc theo ngày, giữ riêng ngày gốc/ngày ghi sổ. Không mở hệ thống lương/kho.
- [x] Excel theo UC-25, cùng bộ lọc/phiên bản với dữ liệu trên UI, có nguồn/cutoff; không chỉ đổi đuôi CSV sang XLSX. Chống công thức từ dữ liệu người dùng. View/export không sửa giao dịch.
- [x] Cập nhật top phim thành tổng người thực vào từ check-in ACCEPTED theo thời điểm check-in, gồm online/tại quầy; retry/reject/in vé không cộng. Lấy dữ kiện qua contract Tickets, giữ tham chiếu Movie lịch sử; chỉ tiêu độc lập doanh thu. Dashboard cũ chỉ là hiện trạng trước G10.

Nghiệm thu: fixture có cash/bank/card, nhiều rạp, capture/refund khác kỳ, late event, fake/Sandbox, kỳ rỗng và chi phí thiếu; đối chiếu từng khoản nguồn. Net = thu - hoàn hoàn tất; average khi 0 đơn = 0; kỳ chốt không bị sửa; người không có quyền không nhập chi phí/xem báo cáo; UI và Excel trùng số liệu.

### G11 — NFR, lưu trữ và nghiệm thu toàn hệ thống — P0/P1

Tiến độ 10/12/2026: chủ dự án chọn nghiệm thu cô lập. Xem
[kết quả G11](../reports/g11-verification.md) và [runbook](../setup/backup-and-long-term-retention.md).
NFR-04/05 đạt trên workload 50 Customer sessions độc lập, p95 đọc ghế 181 ms.
DI-03 đã có backup mã hóa, kiểm tra cutoff, verify/rotate và drill native.
Metadata đã ghi nhận tải chi tiết Booking theo yêu cầu và in vé, gói archive
đã qua xác minh/tra cứu và operator đã xuất dữ liệu theo yêu cầu Admin.
Các bản ghi gốc vẫn được giữ để bảo toàn FK giao dịch và báo cáo. Nghiệm thu
gỡ chi tiết, toàn bộ tình huống BTR và đối soát sau cutoff trước khi mở
mutation vẫn còn mở. Profile recovery cho phép kiểm tra API đọc và chặn
thao tác ghi cùng các worker trên DB phục hồi. Lịch và cảnh báo vận hành thật chỉ bật sau khi chọn
operator, kho dữ liệu và kênh nhận cảnh báo.

| SRS    | Việc làm / bằng chứng nghiệm thu                                                                                                                                                                             |
| ------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| NFR-01 | HTTPS/provider authentication, sai signature/reference/amount/currency/environment/replay đều không tạo xác nhận trái phép; kiểm tra log không có secret/PAN/CVV/QR plaintext. G6/G9 và cấu hình triển khai. |
| NFR-02 | Giữ BCrypt; kiểm tra password/challenge/reset token không plaintext và không lộ log/response. Hồi quy Identity thật trên DB test.                                                                            |
| NFR-03 | API + DB integration cho tranh cùng ghế/nhiều ghế/expiry race/counter-online; đúng một bên thắng, không partial acquire. G5/G8.                                                                              |
| NFR-04 | Workload availability đã công bố trên môi trường test/staging; đo p95 ≤ 2 giây, tỷ lệ lỗi, dataset, cấu hình và khoảng đo; không suy ra từ tốc độ UI mock.                                                   |
| NFR-05 | Ít nhất 50 Customer sessions độc lập đồng thời trong booking workload, không tái dùng cùng cookie; kiểm tra consistency DB và lỗi sau tải, kèm phân bố latency.                                              |
| NFR-06 | Retry/lost response/Pay/callback/reconciliation lặp cho một Attempt không charge/xác nhận/vé trùng. Bổ sung refund/cash idempotency theo yêu cầu chức năng.                                                  |
| NFR-07 | Archive Movie rồi xem lại vé; edit dữ liệu hiện tại không làm sai historical snapshot/quan hệ Hall/Seat/Showtime. Refund giữ purchase history.                                                               |
| NFR-08 | Hall từng có Showtime không đổi layout/physical-seat meaning, kể cả removed/draft/chưa Booking; test cả API và DB constraint.                                                                                |

- [ ] DI-03/D10 tại ADR 0017: triển khai backup đầy đủ ít nhất hằng tuần, giữ 8 bản tuần/12 bản tháng, không yêu cầu backup ngày; target RPO ≤7 ngày/RTO ≤24 giờ. Bản tháng có thể giữ snapshot tuần đã verified; quản lý reference retention riêng. Chỉ xoay khi bản thay thế verified; phát hiện thất bại/missed job, không xóa bản recoverable cuối. Chọn storage/operator/lịch/timezone/alert cụ thể trước rollout, không coi mặc định hosting là đạt.
- [ ] Lưu metadata hoạt động cuối/truy xuất chi tiết/export có chủ đích cuối; cả hai phải quá 1 năm lịch, đúng biên chưa chuyển. Automated aggregate/backup/maintenance không tính; thiếu bằng chứng không suy đoán inactive. Loại future/active/payment/refund/reversal chưa kết luận. Giữ truy xuất metadata riêng, không sửa giao dịch/report khi đọc.
- [ ] Thiết kế cụm archive đầy đủ Booking/ghế/Payment/Ticket/check-in/refund/audit/settings/quote/snapshot và index primary qua public contract. Mã hóa package ngoài DB, giữ ID/master/FK/reference resolution. Kiểm chứng integrity/completeness và restore riêng trước gỡ chi tiết; recheck race/version/access rồi hoàn tất nhất quán, retry không nhân effect. Không tự xóa package dài hạn, không áp retention backup hay 30 ngày lên kho lịch sử.
- [ ] Admin all-date search hiện index/status archive và yêu cầu chi tiết; người vận hành được chủ dự án chỉ định lấy read-only ≤24 giờ tính từ request, audit actor/time/result. Không cấp storage/restore quyền từ role Admin. Không phát lại vé, khôi phục ghế/quyền vào hoặc sửa snapshot đã chốt khi lấy lại.
- [ ] Hiện thực [runbook](../setup/backup-and-long-term-retention.md), diễn tập DB riêng với đủ DB/index/package/key/config/assets, kiểm tra quan hệ và immutable reports. Đối soát provider từ cutoff trước bật mutation liên quan, không gửi charge/refund mới mù quáng. Đo RPO từ cutoff recoverable và RTO từ khai báo sự cố đến usable đã kiểm chứng; lưu evidence. Xem [đối chiếu BTR-01–20](../../tests/traceability/g11.md) để biết phạm vi đã chạy và phần còn mở.
- [x] CO-1/CO-2, AS-1/AS-2: không cho browser vào DB; chuẩn bị seed hierarchy/showtime/config; bổ sung quyền Staff tra cứu giao dịch chỉ đọc khi paid nhưng thiếu vé, không cung cấp credential quản trị provider. Đã kiểm tra role, Cinema, giao dịch trước/sau thu tiền và UI tra cứu.
- [ ] UI-1/HI-1/HI-2/CI-1–3: lỗi nhập/ghế/timeout/payment/check-in có hướng tiếp tục, verification hỗ trợ dán/phím; QR scan/nhập và in dùng được; mail failure không giả thành công; session cookie/CSRF/OIDC và secure transport đúng cấu hình.
- [x] Hồi quy recovery route §5.1: thiếu Movie/Showtime/ghế không tạo hold/Attempt/Ticket; unknown Movie/URL có 404, render failure có 500. D09 giữ /admin/dashboard, /admin/users, /admin/bookings, /admin/movies; thêm /admin/showtimes, /admin/settings, /staff/bookings, /staff/checkin, /staff/create-booking dưới hai layout. Không alias gốc; giữ deep link/proxy và backend authorization. Browser pass 33 ca hồi quy recovery và workspace.

## 6. Thứ tự thực hiện và điều kiện phụ thuộc

| Đợt | Gói                              | Kết quả có thể kiểm tra                                             | Điều kiện chuyển tiếp                                                                       |
| --- | -------------------------------- | ------------------------------------------------------------------- | ------------------------------------------------------------------------------------------- |
| 0   | G0                               | Baseline, các quyết định và contract/migration plan                 | Sai khác nghiệp vụ được ghi rõ, các gói còn blocked không bị tính hoàn thành.               |
| 1   | G1 + G2                          | Config version/snapshot; quyền profile, Google link và email change | Migration trên DB test và Identity regression đạt. Hai gói có thể làm độc lập sau thiết kế. |
| 2   | G3 → G4                          | Admin quản lý dữ liệu thật; public catalog/Showtime thật            | Tạo phim/rạp/layout/suất từ UI qua backend, constraints đúng.                               |
| 3   | G5                               | Hold thật và cạnh tranh ghế                                         | Atomicity/expiry/retry/ownership đúng; không còn dùng demo để quyết định ghế.               |
| 4   | G6 → G7                          | Mua online → Ticket → check-in nhóm                                 | Fake E2E + API/DB tests cho outcome và check-in; provider smoke riêng.                      |
| 5   | G8; G9 khi quyết định đủ         | Bán tại quầy/in; refund có duyệt                                    | Không vi phạm tiền/ghế/lượt vào trong race, replay và provider uncertainty.                 |
| 6   | G10                              | Báo cáo/chi phí/chốt kỳ/Excel                                       | Đối soát với khoản thu/hoàn thực; đầy đủ dữ liệu đầu vào.                                   |
| 7   | G11 xuyên suốt và đợt nghiệm thu | NFR/backup/restore/hồi quy toàn hệ thống                            | Có execution report, số liệu tải và traceability đầy đủ.                                    |

Không ấn định ngày hoàn thành/story point khi chưa chốt D và năng lực nhóm. Không đẩy archive/reset ra R2 chỉ vì backlog cũ ghi R2; đây là kế hoạch cho toàn bộ phạm vi SRS hiện được yêu cầu.

## 7. Kế hoạch kiểm thử và đầu ra

- Mở rộng `tests/test-cases/` theo acceptance criteria ở từng gói; giữ mã case ổn định, thêm cột `SRS-ID`, `BM`, `QD`, `UC`, module, preconditions, steps, expected, data, automation và run result.
- Lập ma trận trong `tests/traceability/` cho đủ **23 ID chức năng, 68 QD, 8 NFR**, cùng CO/RB/DI/UI/HI/CI. Mã backlog cũ ghi cột riêng; không đổi ý nghĩa ID cũ rồi dùng lại test report cũ làm bằng chứng.
- JUnit cho policy/state/quote/công thức; Spring security cho vai trò/ownership/CSRF; PostgreSQL integration cho transaction/trigger/concurrency; TestCafe cho hành trình trình duyệt Customer/Admin/Staff. Tách suite mock UI, real backend + fake provider và Sandbox.
- Dữ liệu kiểm thử deterministic trong DB riêng; clock và điểm đồng bộ cho expiry/race. Không dùng sleep tùy ý hoặc dữ liệu dev/deployed để test ghi.
- Chạy build/lint và test phù hợp mỗi gói; các lệnh hiện có: `npm.cmd run lint:frontend`, `npm.cmd run build:frontend`, `npm.cmd run test:e2e:pages`, `npm.cmd run test:e2e:identity`, và `.\mvnw.cmd test` trong `backend` theo tài liệu môi trường. Bổ sung runner Booking/Payment/Staff/refund/report/load khi triển khai, không coi là đã có sẵn.
- Lưu log/screenshots/load/restore evidence trong `artifacts/` và báo cáo tổng kết được rà soát trong `docs/reports/`. Report ghi commit, build, môi trường, bộ dữ liệu, kết quả Pass/Fail/Blocked/Not Run và defect; không gộp Blocked/Not Run thành Pass.

Điều kiện hoàn tất: mọi yêu cầu trong phạm vi SRS có code thật và bằng chứng nghiệm thu; không còn sai khác tiền/ghế/phân quyền/lượt vào mức nghiêm trọng; các mục tiêu 50 phiên/p95, lịch sử/immutability và restore được đo/kiểm tra. Dữ liệu demo không còn là nguồn quyết định của luồng giao dịch. Tài liệu, migration, code và test cùng mô tả một baseline; các điểm chưa quyết định hoặc chưa thực thi vẫn được ghi rõ, không tuyên bố hệ thống đã đạt SRS.
