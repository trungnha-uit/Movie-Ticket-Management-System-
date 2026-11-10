# Sequence diagram hệ thống đặt vé xem phim

Nguồn: Use_Case_Dat_Ve_Xem_Phim_Theo_Mau_COS(5).docx, UC-01 đến UC-27.
Mỗi UC có một tệp .puml độc lập; tệp Tat_ca_27_Sequence_Diagrams.puml chứa toàn bộ 27 sơ đồ.

## Cách sử dụng

Mở tệp UC_xx.puml trong trình hỗ trợ PlantUML để xem và xuất SVG/PNG.
Có thể sao chép toàn bộ từ @startuml đến @enduml vào trình biên tập PlantUML.
Nếu trình xem chỉ hiển thị một sơ đồ, dùng tệp riêng của UC tương ứng.
CLI: java -jar plantuml.jar -charset UTF-8 -tsvg UC_*.puml

## Mức mô hình và giả định

Đây là sequence diagram thiết kế đề xuất, bám vào nghiệp vụ của tài liệu; chưa đối chiếu mã nguồn hoặc ERD. Giao diện, Backend, CSDL và dịch vụ ngoài là các lifeline khái quát. Tên thông điệp mô tả nghiệp vụ, không khẳng định tên API hay tên bảng đã triển khai. Có thể tách Backend thành Controller và Service khi chốt thiết kế chi tiết.
Các API được bảo vệ luôn cần kiểm tra quyền; sơ đồ ghi tiền điều kiện để không lặp luồng đăng nhập. Các khối critical biểu diễn yêu cầu loại trừ cạnh tranh ở mức thiết kế. Khi triển khai cần transaction, khóa hoặc cập nhật có điều kiện và ràng buộc duy nhất; chỉ vẽ critical chưa bảo đảm tính nguyên tử. Không bao transaction CSDL quanh cuộc gọi mạng tới provider.
ref là tham chiếu đến hành vi ở sơ đồ khác. UC-13 được tái sử dụng cho bán tại quầy với quyền Staff của UC-27, thay quyền Customer của luồng online.

## Điểm cần thống nhất trong đặc tả

UC-17 chưa ghi bước BLOCK các ghế yêu cầu hoàn; sơ đồ thể hiện bước này theo UC-18 A2. Ghế đang chờ hoàn không được dùng để check-in; các ghế còn lại vẫn dùng được.
UC-18 bước 6 chưa xác định rõ thời điểm giải phóng ghế. Bản vẽ đề xuất: khi duyệt ghi đang xử lý; chỉ chốt đã hoàn và giải phóng phần ghế liên quan sau khi provider xác nhận hoàn thành. Từ chối thì gỡ BLOCK do yêu cầu này và giữ BOOKED. Cần chốt lại quy tắc này trước triển khai, đặc biệt nếu cho khách vào phần ghế còn lại trong lúc chờ hoàn.
UC-25 chưa cung cấp công thức chi tiết ngay trong bảng use case; sơ đồ tham chiếu QD60–QD68, không tự đặt công thức kế toán.
Thao tác hủy form trước khi gửi chỉ xảy ra trên giao diện; không tạo bản ghi mới. Các nhánh lỗi tập trung vào nhánh ảnh hưởng trạng thái nghiệp vụ, không liệt kê mọi lỗi mạng cho mọi màn hình.

## Danh mục

- UC_01.puml — UC-01 Đăng ký tài khoản Customer
- UC_02.puml — UC-02 Xác minh email đăng ký
- UC_03.puml — UC-03 Gửi lại mã xác minh
- UC_04.puml — UC-04 Đăng nhập bằng email và mật khẩu
- UC_05.puml — UC-05 Đăng nhập hoặc đăng ký bằng Google
- UC_06.puml — UC-06 Đăng xuất
- UC_07.puml — UC-07 Khôi phục mật khẩu
- UC_08.puml — UC-08 Liên kết tài khoản Google
- UC_09.puml — UC-09 Xem và cập nhật hồ sơ cá nhân
- UC_10.puml — UC-10 Thay đổi email có xác minh
- UC_11.puml — UC-11 Tra cứu và xem chi tiết phim
- UC_12.puml — UC-12 Tra cứu và chọn suất chiếu
- UC_13.puml — UC-13 Chọn và giữ ghế
- UC_14.puml — UC-14 Tạo hoặc thử lại thanh toán
- UC_15.puml — UC-15 Xử lý kết quả thanh toán và xác nhận mua
- UC_16.puml — UC-16 Xem vé và lịch sử đặt vé
- UC_17.puml — UC-17 Gửi yêu cầu hoàn tiền
- UC_18.puml — UC-18 Xem xét và xử lý yêu cầu hoàn tiền
- UC_19.puml — UC-19 Quản lý phim
- UC_20.puml — UC-20 Quản lý địa điểm, rạp và phòng chiếu.
- UC_21.puml — UC-21 Gán sơ đồ ghế cho phòng chiếu
- UC_22.puml — UC-22 Quản lý suất chiếu
- UC_23.puml — UC-23 Cấu hình thông số hệ thống
- UC_24.puml — UC-24 Nhập dữ liệu chi phí phục vụ báo cáo
- UC_25.puml — UC-25 Xem và xuất báo cáo doanh thu, lợi nhuận
- UC_26.puml — UC-26 Xác nhận nhóm vào rạp bằng QR
- UC_27.puml — UC-27 Bán vé và ghi nhận vào rạp tại quầy
