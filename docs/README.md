# Tài liệu dự án

| Nội dung | Tài liệu hiện hành |
|---|---|
| Đặc tả gốc | [SRS](reports/Software_Requirements_Specification.docx), [Use Case](reports/Use_Case.docx) |
| Spec tổng hợp và dependency | [Project spec](requirements/project-spec.md), [thư viện/dịch vụ và thứ tự triển khai](setup/dependencies.md) |
| Quy tắc và thuật ngữ | [AGENTS](../AGENTS.md), [nghiệp vụ chi tiết](requirements/business-rules.md), [CONTEXT](../CONTEXT.md) |
| Chênh lệch SRS/code, D01–D10 và G1–G11 | [Kế hoạch đồng bộ](planning/srs-alignment-plan.md) |
| Kiến trúc và quyết định | [Software structure](design/software-structure.md), [ADRs](adr/) |
| Database | [Hướng dẫn](database/README.md), [triển khai Supabase](database/supabase-deployment-2026-11-17.md) |
| Kiểm thử | [Test plan](test/test-plan.md), [cách chạy](setup/running-tests.md), [traceability](../tests/traceability/README.md) |

## File có thể bỏ hoặc lưu trữ

Rà soát ngày 17/11/2026; **chưa xóa file nào**. Tài liệu cũ có thể vẫn cần để nộp môn học hoặc giữ lịch sử quyết định.

| File | Đề xuất và điều kiện |
|---|---|
| [requirements/usecase.docx](requirements/usecase.docx) | **Bỏ được**: file rỗng, 0 byte; Use Case hiện hành nằm trong `reports/`. |
| [design/README.md](design/README.md) | **Bỏ được**: chỉ là mô tả thư mục mẫu, không chứa thiết kế riêng. |
| [reports/README.md](reports/README.md) | **Bỏ được**: chỉ là mô tả thư mục mẫu. |
| [SRS dự thảo Word](requirements/software-requirements-specification-vi.docx), [HTML](requirements/software-requirements-specification-vi.html) | **Lưu trữ/bỏ bản dự thảo**: bản 22/10 đã được SRS trong `reports/` và D01–D10 cập nhật. Trước khi bỏ HTML, sửa liên kết trong `test/test-plan.md`. |
| [test/test-plan.docx](test/test-plan.docx) | **Bỏ nếu không cần nộp Word**: bản v1.0 ngày 26/10 chưa có D09/D10; Markdown hiện hành đã cập nhật. Nếu cần nộp, xuất lại Word. |
| [Báo cáo frontend 05/10](reports/2026-10-05-frontend-implementation.md) | **Lưu trữ**: ghi nhận demo và các quy tắc cũ; giữ nếu cần báo cáo tiến độ lịch sử. |
| [Project information PDF](requirements/project-information-group-3.pdf) | **Có thể bỏ bản xuất** nếu không cần PDF nộp: gần trùng DOCX cùng tên; giữ bản nguồn và kiểm tra khác biệt nhỏ trước. |
| [Product backlog PDF](requirements/online-movie-ticket-booking-product-backlog.pdf) | **Có thể bỏ bản xuất** sau khi đối chiếu: gần trùng DOCX cùng tên, chưa hoàn toàn giống nhau. |
| [Admin cancellation considerations](planning/admin-booking-cancellation-considerations.md) | **Gộp rồi bỏ**: phần hoàn tiền đã có ADR 0009/0012/0013/0016. Giữ quyết định hoãn email thông báo; sửa liên kết trong admin dashboard design, test plan và alignment plan trước khi bỏ. |
| [current_db.before-alignment.sql](database/current_db.before-alignment.sql) | **Lưu trữ**: snapshot đầu vào cũ, không phải migration. Chỉ bỏ nếu không cần truy vết đầu vào; cập nhật database guide, `design/DB.md` và tham chiếu trong generator. |

## Nên giữ

- SRS/Use Case hiện hành, ADRs, nghiệp vụ chi tiết, alignment plan, thiết kế hiện hành, runbook và biên bản triển khai DB.
- `reports/Sequence_Diagram.docx`, `reports/Active_Diagram.docx` và 54 file PlantUML: bản báo cáo và nguồn sơ đồ có vai trò khác nhau, chưa đủ căn cứ coi là trùng thừa.
- `database/current_db.sql`: dù được sinh tự động, quy trình build/kiểm chứng hiện tại vẫn sử dụng file này.
- DOCX thông tin dự án/backlog và Excel sprint nếu còn dùng làm hồ sơ môn học.
