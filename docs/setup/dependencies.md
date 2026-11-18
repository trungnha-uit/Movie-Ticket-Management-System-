# Dependencies và thứ tự triển khai

Ngày kiểm kê: 18/11/2026. Phục vụ [project spec](../requirements/project-spec.md). Đây là inventory theo repo và các phụ thuộc triển khai đã ghi trong kiến trúc/kế hoạch, không phải danh sách phiên bản mới nhất hay yêu cầu nâng cấp thư viện.

## 1. Nguồn và quy tắc

Nguồn cài đặt: [root package.json](../../package.json), [frontend package.json](../../frontend/package.json), [TestCafe package.json](../../tests/e2e/testcafe/package.json), [package-lock](../../package-lock.json), [backend pom.xml](../../backend/pom.xml) và [Maven wrapper](../../backend/.mvn/wrapper/maven-wrapper.properties). Các dependency Java không có version riêng do Spring Boot/BOM quản lý; không tự pin phiên bản rời khỏi BOM.

Các số bên dưới là declared range và resolved version trong lockfile, chưa phải xác nhận package đang cài hoặc build thành công. Cài npm từ root để bao gồm hai workspace; Java do Maven quản lý. Chỉ thêm thư viện khi thực hiện chức năng tương ứng, cập nhật manifest/lock và kiểm tra tương thích.

## 2. Runtime và công cụ

| Thành phần | Baseline trong repo / mục đích |
|---|---|
| Node.js + npm | [Setup hiện hành](frameworks.md) ghi môi trường đã dùng Node 24/npm 11. Lockfile Vite hiện yêu cầu Node `^20.19.0 || >=22.12.0`; cần chọn runtime thỏa toàn bộ package engines, không chỉ React. |
| JDK | Target Java 21 trong pom; cần JDK và `JAVA_HOME` cho build/postinstall. |
| Maven | Dùng `backend/mvnw.cmd`; distribution wrapper hiện 3.9.16, không cần cài Maven global riêng. |
| PostgreSQL | Service DB ngoài npm; dev/test/prod tách dữ liệu. Live 17.6 được ghi trong biên bản 17/11, không phải yêu cầu cài lại live. |
| Browser | Chrome/Chromium cho các runner TestCafe hiện có. |
| Docker | Dùng khi chạy fixture DB/OIDC/mail theo test setup; không phải yêu cầu triển khai sản phẩm bằng Docker ở mọi môi trường. |

## 3. Frontend đã khai báo

| Dependency | Range → lockfile | Vai trò |
|---|---|---|
| `react`, `react-dom` | `^19.2.8` → `19.3.0` | UI và render web. |
| `react-router-dom` | `^7.18.4` → `7.18.4` | Public/Customer/Admin/Staff routes. |
| `qrcode.react` | `^4.2.0` → `4.2.0` | Hiển thị QR; không thực hiện scan, xác thực hay check-in. |
| `lucide-react` | `^1.49.0` → `1.49.0` | Icons; hiện được khai báo cả root và frontend. |
| `typescript` | `~6.0.2` → `6.0.3` | Typecheck/build. |
| `vite` | `^8.3.0` → `8.3.1` | Dev server và frontend bundling. |
| `tailwindcss`, `@tailwindcss/vite` | `^4.3.3` → `4.3.3` | Styling và plugin Vite. |

Build/lint còn có `@vitejs/plugin-react`, `@types/node`, `@types/react`, `@types/react-dom`, `eslint`, `@eslint/js`, `typescript-eslint`, `eslint-plugin-react-hooks`, `eslint-plugin-react-refresh`, `globals`. Exact ranges tại frontend manifest; không cần cài riêng từng package ngoài workspace installation.

## 4. Backend đã khai báo

Spring Boot parent **4.1.1**; Java target **21**. Các artifact sau nằm trong pom:

| Dependency | Mục đích / scope |
|---|---|
| `spring-boot-starter-webmvc` | REST controller/JSON. |
| `spring-boot-starter-data-jpa` | Persistence/JPA; phối hợp transaction với constraints/functions DB. |
| `spring-boot-starter-security` | Session, CSRF, role/authorization, password hashing. |
| `spring-boot-starter-validation` | Validate input ở boundary. |
| `spring-boot-starter-security-oauth2-client` | Google OIDC hiện hành. |
| `spring-boot-starter-mail` | SMTP adapter; email provider còn có Resend adapter trong code. |
| `org.postgresql:postgresql` | JDBC driver, runtime scope. |
| `me.paulschwarz:springboot4-dotenv` | Dev env loader, optional; version do `spring-dotenv-bom:5.1.0` quản lý. |
| `org.projectlombok:lombok` | Annotation processing, optional. |
| `spring-boot-devtools` | Dev convenience, runtime/optional. |
| `spring-boot-starter-data-jpa-test`, `-security-test`, `-validation-test`, `-webmvc-test` | Backend tests, test scope. JUnit/Mockito theo dependency graph của starters. |

Không cần Supabase Auth SDK cho Identity vì backend hiện sở hữu account/session. PostgreSQL JDBC phục vụ DB; tích hợp poster storage đã có backend adapter, không đưa service-role key vào browser.

## 5. Testing và capability còn thiếu

| Thành phần | Hiện trạng / thời điểm cần |
|---|---|
| TestCafe | Đã khai báo `^3.7.6`, lock `3.7.6` trong workspace E2E. Dùng acceptance browser; có suite mock và suite backend/fixtures, cần phân biệt bằng chứng. |
| SQL verification | Có `check-database-alignment.mjs` và builders trong `tests/test-data/`; xem DB guide cho runner PGlite và giới hạn. Không suy native race từ kiểm tra đơn tiến trình. |
| OpenAPI | Contract API mới là việc G0 trở đi; chưa có generator/UI dependency trong pom. Có thể viết spec trước; chọn tooling/version khi triển khai. |
| Flyway | Được dự kiến trong tài liệu, chưa có trong pom và startup chưa tự migration. Chỉ bổ sung sau khi kiểm tra lịch sử DB/strategy; không auto-replay V1–V5 lên live. |
| Vitest + React Testing Library | Dự kiến cho focused component tests, chưa khai báo trong frontend manifest. Không bắt buộc thêm chỉ để viết tài liệu. |
| QR scanner | G7 cần capability đọc QR bằng camera hoặc thiết bị nhập mã; `qrcode.react` chỉ render. Chọn implementation khi làm Staff UI và kiểm tra camera/browser permissions. |
| Excel writer | G10 cần XLSX thực với filter/version/source đúng và chống formula injection; CSV hiện tại không thay thế. Chưa chọn thư viện. |
| Load/restore tools | G11 cần chạy 50 sessions, đo p95 và diễn tập phục hồi. Chưa chọn công cụ load test hay bổ sung hạ tầng từ tài liệu này. |

Không coi các capability còn thiếu là dependency đã cài, và không tự thêm package/version chưa được kiểm tra.

## 6. Dịch vụ ngoài và cấu hình

| Dịch vụ | Cần cho | Điều kiện tích hợp |
|---|---|---|
| PostgreSQL/Supabase | Persistence | JDBC backend, credentials server-side; quyền RLS/grants theo schema. [DB guide](../database/README.md). |
| Supabase poster storage | Poster phim | Bucket/credential backend theo ADR 0007; không dùng bucket public poster làm kho archive giao dịch. |
| Resend hoặc SMTP | Xác minh email/reset | Chọn một adapter, sender/domain phù hợp, timeout và rollback khi gửi lỗi. |
| Google OIDC | Social Customer login/link | Client credentials/redirect, state/nonce, subject và verified claim; tests dùng OIDC fixture. |
| Fake Payment Provider | Dev/test | Deterministic outcomes, không lẫn tiền thật/báo cáo thật. |
| SePay | Bank transfer | Backend xác thực kết quả và capability query/cancel/refund; Test Mode tách live. Chưa coi khả năng hoàn tự động là đã xác minh. |
| PayPal Sandbox | Card testing | Credential/quote/amount/currency và UI provider; không mở rộng thành PayPal live card processing. |
| Kho backup/archive + operator | G11 | Storage ngoài DB, mã hóa/key recovery, quyền truy cập/retention và restore được đo; DB metadata không tự cung cấp hạ tầng này. |

Tên env đã có nằm trong [.env.example](../../.env.example): nhóm `POSTGRES_*`, pool `SPRING_DATASOURCE_HIKARI_*`, `GOOGLE_*`, `IDENTITY_MAIL_*`, `RESEND_API_KEY` hoặc `SPRING_MAIL_*`, `SUPABASE_*`, `POSTER_STORAGE_BUCKET`, `TICKET_QR_KEYS`. Dùng `TEST_DB_*` cho DB test riêng theo [test setup](running-tests.md). Không log giá trị, không dùng `VITE_*` cho secret; khóa QR lịch sử phải được giữ để đọc vé cũ. Env Payment/archive sẽ cần contract riêng khi triển khai, chưa được tự đặt như cấu hình đã tồn tại.

## 7. Dependency giữa các gói G0–G11

Đây là điều kiện tích hợp/nghiệm thu; có thể phát triển UI/contract bằng fake trước nhưng không nghiệm thu toàn luồng khi dependency chưa sẵn sàng. Chi tiết và AC tại [alignment plan](../planning/srs-alignment-plan.md).

| Gói | Đầu vào cần có | Đầu ra / gói sử dụng |
|---|---|---|
| G0 — Baseline/contracts | SRS, D01–D10, schema thực tế, kiến trúc | Ownership/contract/error/auth/clock/test conventions cho các gói sau. |
| G1 — Settings | G0, D01/D09, persistence đã nâng cấp | API/UI settings và snapshots dùng bởi G4/G5/G7/G8/G9. |
| G2 — Identity | G0, Identity hiện có, D04, mail/OIDC fixtures | Customer-only profile/reset, email change/link, principal/role/Staff assignment contracts. |
| G3 — Catalog/Venue | G0 và quyền Identity | Dữ liệu phim/rạp/Hall/layout thật và check-in offsets cho G4/G5/G8. |
| G4 — Scheduling | G1/G3 và auth | Showtime/giá/buffer thật; mutation guard phối hợp Booking/Payment; G5 sử dụng. |
| G5 — Booking | G1/G3/G4, Identity | Atomic hold, ownership, snapshot giá/deadline, expiry/recovery; G6/G8 sử dụng. |
| G6 — Payment/issuance | G5, Ticket issuance contract, provider adapter | Verified receipt/attempt/reconciliation, confirmation nhất quán; G7/G8/G9/G10 sử dụng. |
| G7 — Tickets/Validation | G6, Identity Staff, Venue window; refund-right contract thống nhất với G9 | Vé/QR/history/check-in E=N−A−R−B, actual admission audit; G8/G9/G10 sử dụng. |
| G8 — Counter | G2 scope Staff, G5/G6/G7 | Walk-in/cash/verified transfer, in/in lại và confirm nhóm riêng; nguồn cho G10. |
| G9 — Refund | G1 policy, G6 money/budget/provider capability, G7 rights/admissions | Request/Admin review/completion/blocks và safe reconciliation; nguồn cho G10. |
| G10 — Reports | Thu G6/G8, hoàn G9, actual admissions G7, external inputs và closing contracts | BM22/BM23/filter/snapshot/adjustment/Excel có source trace. |
| G11 — NFR/operations | Security/observability từ đầu; toàn luồng tích hợp và backup/archive infrastructure khi nghiệm thu | Load/concurrency evidence, measured restore, archive/retrieval; không chờ cuối dự án mới thiết kế. |

G7 và G9 cùng phụ thuộc contract quyền vé, không tạo vòng gọi repository. G6 cần issuance contract sớm; không chờ G7 UI để xác nhận tiền mà chưa bảo đảm vé. G10 có thể xây UI bằng fixture trước nhưng phải tích hợp đủ nguồn trước chốt báo cáo.

## 8. Cài đặt và kiểm chứng

Từ root, chuẩn bị JDK/Node và mạng tải package:

```powershell
npm.cmd ci
```

`postinstall` chạy Maven wrapper `dependency:go-offline`; không khởi động backend, tạo DB hay áp migration. Nếu thay dependency, dùng `npm.cmd install` để cập nhật lockfile đúng workspace và review diff.

Các lệnh đã có, chạy từ root:

```powershell
npm.cmd run lint:frontend
npm.cmd run build:frontend
npm.cmd run test:e2e:browser
npm.cmd run test:e2e:pages
npm.cmd run test:e2e:identity
```

Backend tests cần đúng cấu hình DB: dùng Maven wrapper trong `backend/` theo [running-tests](running-tests.md). Không để test mutation tự fallback vào DB dự án. Đối với SQL, regenerate/check theo [DB verification](../database/README.md#verification); không chạy generated schema lên DB đã nâng cấp. Mỗi dependency mới cần cài/build/test tương ứng và ghi kết quả thực, không lấy tài liệu inventory làm bằng chứng Pass.
