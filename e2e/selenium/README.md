# Kiểm thử giao diện bằng Selenium và TestNG

Dùng Windows PowerShell 5.1 hoặc PowerShell 7 trên Windows ở thư mục gốc dự án. Chạy thử 6 ca rồi xem [kế hoạch kiểm thử](TEST-PLAN.md) để chọn phạm vi tiếp theo.

```powershell
.\e2e\selenium\run.ps1 -Plan Smoke -Headless
```

## Chuẩn bị

- Cần Java 25 với `JAVA_HOME`, Chrome, ChromeDriver cùng phiên bản chính, thư viện Maven trong bộ nhớ đệm và các gói npm của frontend. Có thể truyền đường dẫn bằng `-ChromeDriver`.
- Cần SQL Server tại `localhost:1433` và `sqlcmd`. Tài khoản Windows phải đọc được lịch sử Flyway và danh mục gói của `gym_management`, tạo và xóa DB tạm, cấp quyền cho tài khoản ứng dụng trong DB vừa tạo. Dùng thông tin kết nối hiện có trong `backend/.env`.
- Để trống cổng 18081 và 14200. Trình chạy tự đóng gói backend và khởi động hai tiến trình riêng. Không cần dừng ứng dụng ở cổng 8081 và 4200.

## Dữ liệu

Mỗi lần chạy tạo một DB có tên `gym_management_e2e_<mã ngẫu nhiên>`. Flyway dựng lược đồ. [Dữ liệu kiểm thử](fixtures.sql) đối chiếu phiên bản và checksum với DB chính, sao chép thông tin 5 gói tham chiếu, rồi tạo hội viên, lịch, lịch sử tập và giao dịch giả. Mật khẩu dùng một lần chỉ tồn tại trong phiên kiểm thử. Không sao chép tài khoản, khóa, giao dịch hay hồ sơ hội viên từ DB chính.

SePay ở chế độ TEST, không mở ngrok, không đối soát tự động và không gọi Gemini. Đọc ảnh QR kiểm tra được luồng xử lý ảnh. Webcam, ngân hàng và dịch vụ AI thật nằm ngoài phạm vi. Khi kết thúc, trình chạy dừng các tiến trình do nó tạo và xóa DB của lượt đó.

## Chạy theo mã và xem báo cáo

```powershell
.\e2e\selenium\run.ps1 -List
.\e2e\selenium\run.ps1 -Case TC-BOOK-02,TC-BOOK-03 -Details -Headless
```

Mở `e2e/selenium/target/run-*/Report.md` để xem kỹ thuật, kỳ vọng, thực tế, thời gian và ảnh từng ca. Báo cáo TestNG nằm trong `testng/index.html` của cùng lượt. Nếu khởi động thất bại, kiểm tra `target/api.log`, `target/api.err` và `target/ui.err`.

## Danh mục 95 ca

| Mã ca | Chức năng | Kịch bản và tiêu chí |
|---|---|---|
| `TC-AUTH-01` | Đăng nhập và đăng xuất | Từ chối mật khẩu sai |
| `TC-AUTH-02` | Đăng nhập và đăng xuất | Đăng nhập thiếu dữ liệu |
| `TC-AUTH-03` | Đăng nhập và đăng xuất | Đăng nhập MEMBER và kiểm tra mã hồ sơ |
| `TC-AUTH-04` | Đăng nhập và đăng xuất | Đăng xuất rồi truy cập lại hồ sơ phải về đăng nhập |
| `TC-REG-01` | Đăng ký tài khoản hội viên | Từ chối đăng ký trùng email mẫu |
| `TC-REG-02` | Đăng ký tài khoản hội viên | Đăng ký thiếu dữ liệu |
| `TC-REG-03` | Đăng ký tài khoản hội viên | Đăng ký từ chối mật khẩu 5 ký tự |
| `TC-REG-04` | Đăng ký tài khoản hội viên | Đăng ký mới, lưu chiều cao và cân nặng, đổi mật khẩu, đăng nhập lại, kiểm tra chưa hiển thị QR và xóa hội thoại thử |
| `TC-PERM-01` | Phân quyền truy cập | Khách mở trang quản trị phải về đăng nhập |
| `TC-PERM-02` | Phân quyền truy cập | Khách bị chặn tại /portal/payment /portal/profile /portal/my-qr /ai-coach |
| `TC-PERM-03` | Phân quyền truy cập | Chuyển hướng hội viên khỏi báo cáo quản trị |
| `TC-PERM-04` | Phân quyền truy cập | Hội viên bị chặn tại /admin/accounts /admin/staff /admin/dashboard |
| `TC-PERM-05` | Phân quyền truy cập | Hội viên bị chặn tại /admin/payments /admin/packages /admin/memberships /admin/members |
| `TC-PERM-06` | Phân quyền truy cập | Hội viên bị chặn tại /admin/rooms /admin/trainers /admin/schedule /admin/bookings /admin/qr-checkin |
| `TC-PERM-07` | Phân quyền truy cập | Nhân viên bị chuyển hướng khỏi trang tài khoản |
| `TC-PERM-08` | Phân quyền truy cập | Nhân viên bị chặn tại /admin/staff /admin/reports |
| `TC-PERM-09` | Phân quyền truy cập | Nhân viên bị chặn tại /portal/dashboard /portal/booking /portal/history /portal/workout-history /portal/profile /portal/my-qr /portal/payment |
| `TC-PERM-10` | Phân quyền truy cập | Quản trị viên bị chặn tại /portal/workout-history |
| `TC-PROF-01` | Hồ sơ và mật khẩu cá nhân | Hồ sơ đúng tài khoản, có trường chiều cao và cân nặng |
| `TC-PROF-02` | Hồ sơ và mật khẩu cá nhân | Từ chối đổi mật khẩu khi mật khẩu hiện tại sai |
| `TC-PROF-03` | Hồ sơ và mật khẩu cá nhân | Đổi mật khẩu ngắn hơn 6 ký tự |
| `TC-PROF-04` | Hồ sơ và mật khẩu cá nhân | Đổi mật khẩu với xác nhận khác nhau |
| `TC-PROF-05` | Hồ sơ và mật khẩu cá nhân | Hồ sơ ở chiều rộng 390 px không tràn trang |
| `TC-ACC-01` | Quản lý tài khoản | Tạo, sửa tên và xác nhận trạng thái đã khóa |
| `TC-ACC-02` | Quản lý tài khoản | Bảng tài khoản hiển thị người dùng mẫu |
| `TC-ACC-03` | Quản lý tài khoản | Thiếu họ tên tài khoản |
| `TC-ACC-04` | Quản lý tài khoản | Đổi sang MEMBER, tra cứu hồ sơ vừa tạo, khóa và mở khóa tài khoản |
| `TC-ACC-05` | Quản lý tài khoản | Chặn tạo tài khoản trùng email hội viên mẫu |
| `TC-EMP-01` | Quản lý nhân viên | Thêm, sửa họ tên, cho nghỉ việc và chọn khóa tài khoản liên kết |
| `TC-EMP-02` | Quản lý nhân viên | Tìm chính xác mã DEMO-STAFF bằng ô tìm kiếm trong danh sách nhân viên |
| `TC-EMP-03` | Quản lý nhân viên | Thiếu email nhân viên |
| `TC-EMP-04` | Quản lý nhân viên | Nhân viên nghỉ phép rồi trở lại |
| `TC-MEM-01` | Quản lý hội viên | Tạo, đối chiếu tên trên thẻ QR, sửa tên, ngừng hoạt động và chọn khóa tài khoản |
| `TC-MEM-02` | Quản lý hội viên | Tìm DEMO-01 theo mã và DEMO-13 theo tên tiếng Việt |
| `TC-MEM-03` | Quản lý hội viên | Thiếu email hội viên |
| `TC-MEM-04` | Quản lý hội viên | Kích hoạt lại hồ sơ hội viên |
| `TC-PKG-01` | Danh mục gói tập | Thêm, đổi tên, ngừng bán, xóa và tìm lại |
| `TC-PKG-02` | Danh mục gói tập | Danh mục hiển thị giá gói Nâng cao 90 ngày |
| `TC-PKG-03` | Danh mục gói tập | Thiếu mã gói |
| `TC-PKG-04` | Danh mục gói tập | Từ chối trùng mã gói |
| `TC-PKG-05` | Danh mục gói tập | Từ chối giá gốc thấp hơn giá bán |
| `TC-MBS-01` | Đăng ký, gia hạn và hủy gói | Tạo đơn hộ, hội viên xác nhận, kiểm tra trạng thái chờ thanh toán, mã mô phỏng SePay và hủy đăng ký |
| `TC-MBS-02` | Đăng ký, gia hạn và hủy gói | Hiển thị gói đang hiệu lực và bảng giá có gói Nâng cao 90 ngày |
| `TC-MBS-03` | Đăng ký, gia hạn và hủy gói | Chưa chọn hội viên và gói |
| `TC-MBS-04` | Đăng ký, gia hạn và hủy gói | Chặn đăng ký thứ hai khi chờ hội viên xác nhận |
| `TC-MBS-05` | Đăng ký, gia hạn và hủy gói | Gia hạn gói hết hạn của DEMO-19, hủy đơn chờ và giữ gói cũ |
| `TC-MBS-06` | Đăng ký, gia hạn và hủy gói | Hội viên xem và xác nhận đăng ký gói Nâng cao 90 ngày. Kiểm tra mã đơn và đơn chờ sau tải lại. Quản trị viên hủy đúng đơn thử |
| `TC-PAY-01` | Thanh toán | Không tạo hoàn tiền hoặc ghi giảm thủ công trên giao dịch đã thu |
| `TC-PAY-02` | Thanh toán | Không tạo QR khi chưa chọn đăng ký |
| `TC-PAY-03` | Thanh toán | Giữ bộ lọc trạng thái thu, đối soát và lịch sử hoàn tiền |
| `TC-ROOM-01` | Quản lý phòng tập | Thêm, sửa tên, chuyển sang bảo trì, xóa và tìm lại |
| `TC-ROOM-02` | Quản lý phòng tập | Tra cứu phòng Studio Group-X |
| `TC-ROOM-03` | Quản lý phòng tập | Thiếu mã phòng |
| `TC-ROOM-04` | Quản lý phòng tập | Từ chối trùng mã phòng |
| `TC-ROOM-05` | Quản lý phòng tập | Chặn xóa phòng có lịch |
| `TC-ROOM-06` | Quản lý phòng tập | Từ chối sức chứa phòng bằng 0 |
| `TC-TRN-01` | Quản lý huấn luyện viên | Thêm, sửa tên, chuyển sang nghỉ phép, xóa và tìm lại |
| `TC-TRN-02` | Quản lý huấn luyện viên | Tra cứu huấn luyện viên của lớp Yoga |
| `TC-TRN-03` | Quản lý huấn luyện viên | Thiếu mã huấn luyện viên |
| `TC-TRN-04` | Quản lý huấn luyện viên | Từ chối trùng mã HLV |
| `TC-TRN-05` | Quản lý huấn luyện viên | Chặn xóa HLV có lịch sắp diễn ra |
| `TC-SCH-01` | Xếp và hủy lịch lớp | Tạo lớp với phòng riêng, sửa tên và sức chứa, hủy lớp rồi xóa phòng |
| `TC-SCH-02` | Xếp và hủy lịch lớp | Lịch lớp có tên lớp và phòng được xếp |
| `TC-SCH-03` | Xếp và hủy lịch lớp | Từ chối xếp lớp khi chưa chọn phòng |
| `TC-SCH-04` | Xếp và hủy lịch lớp | Trùng phòng cùng giờ |
| `TC-SCH-05` | Xếp và hủy lịch lớp | Trùng HLV giữa hai phòng, ngăn xếp PT chưa liên kết |
| `TC-SCH-06` | Xếp và hủy lịch lớp | Lớp vượt sức chứa phòng |
| `TC-SCH-07` | Xếp và hủy lịch lớp | Hủy lớp đồng thời hủy lượt đặt |
| `TC-SCH-08` | Tập riêng với PT | Liên kết tài khoản TRAINER, chặn đơn giá âm, tạo 4 buổi theo tuần, chặn chuỗi PT trùng giờ ở phòng khác, DEMO-01 đặt bằng lượt kèm gói. Kiểm tra ba phiên ADMIN, EMPLOYEE và TRAINER đang mở tự cập nhật số chỗ trong 8 giây mà không tải lại trang. Kiểm tra danh sách người đặt, quyền PT, đơn giá đã lưu và tiền công bằng 0 khi buổi chưa hoàn thành. Hủy và kiểm tra trả lượt. |
| `TC-BOOK-01` | Đặt chỗ, hủy và điểm danh | Đặt lớp Yoga và hủy chính lượt vừa tạo |
| `TC-BOOK-02` | Đặt chỗ, hủy và điểm danh | Lớp đầy chỉ cho vào hoặc rời danh sách chờ. Lớp còn 1/2 chỗ cho phép đặt |
| `TC-BOOK-03` | Đặt chỗ, hủy và điểm danh | Mở xác nhận rồi đóng, giữ nguyên số chỗ |
| `TC-BOOK-04` | Đặt chỗ, hủy và điểm danh | Đặt lịch ở chiều rộng 390 và 768 px không tràn trang |
| `TC-BOOK-05` | Đặt chỗ, hủy và điểm danh | Thiếu lớp và hội viên |
| `TC-BOOK-06` | Đặt chỗ, hủy và điểm danh | Đặt hộ trên lớp thử, hủy lượt đặt, kiểm tra số chỗ, hủy lớp và xóa phòng |
| `TC-BOOK-07` | Đặt chỗ, hủy và điểm danh | Từ chối đặt hộ khi hết hạn |
| `TC-BOOK-08` | Đặt chỗ, hủy và điểm danh | Từ chối đặt hai lần và giữ nguyên 1/8 chỗ |
| `TC-BOOK-09` | Đặt chỗ, hủy và điểm danh | Chặn điểm danh trước giờ, chọn đúng buổi đã kết thúc, xác nhận, check-out và kiểm tra hoàn thành tự động |
| `TC-BOOK-10` | Đặt chỗ, hủy và điểm danh | Chặn điểm danh trước giờ, đợi lớp kết thúc rồi ghi nhận vắng mặt |
| `TC-BOOK-11` | Đặt chỗ, hủy và điểm danh | Từ chối đặt hai lớp trùng giờ |
| `TC-BOOK-12` | Đặt chỗ, hủy và điểm danh | Từ chối đặt vượt chỗ cuối cùng và giữ nguyên 1/1 chỗ |
| `TC-BOOK-13` | Đồng bộ bốn vai trò | Dùng member01, trainer, admin và staff. Kiểm tra tìm tên, đặt và hủy buổi PT thực hành lúc 14 giờ ngày mai, đối chiếu mã đặt, danh sách HLV và lượt PT hoàn lại. Cần DEMO-01 còn lượt và buổi trống. |
| `TC-QR-01` | Thẻ QR và kiểm soát ra vào | Quét PNG hợp lệ, chặn quét trùng, xác nhận tự tập và ghi giờ ra |
| `TC-QR-02` | Thẻ QR và kiểm soát ra vào | Thẻ DEMO-01 có ảnh PNG |
| `TC-QR-03` | Thẻ QR và kiểm soát ra vào | Thẻ DEMO-19 có ảnh PNG |
| `TC-QR-04` | Thẻ QR và kiểm soát ra vào | Quét PNG DEMO-19 hết hạn phải bị từ chối |
| `TC-QR-05` | Thẻ QR và kiểm soát ra vào | Lịch sử tập hiển thị lượt đã ra về |
| `TC-AI-01` | Trợ lý AI Coach | Lịch Yoga và nguồn tham khảo khi Gemini tắt |
| `TC-DASH-01` | Trang tổng quan quản trị | Trang tổng quan có chỉ số hội viên và doanh thu |
| `TC-DASH-02` | Trang tổng quan quản trị | Tên hiển thị quản trị viên đúng dấu tiếng Việt |
| `TC-RPT-01` | Báo cáo doanh thu | Báo cáo doanh thu chuyển từ 6 sang 12 tháng |
| `TC-RPT-02` | Báo cáo doanh thu | Đối chiếu tổng doanh thu và số giao dịch với biểu đồ 3 tháng |
| `TC-RPT-03` | Báo cáo doanh thu | Đối chiếu tổng doanh thu và số giao dịch với biểu đồ 6 tháng |
| `TC-RPT-04` | Báo cáo doanh thu | Đối chiếu tổng doanh thu và số giao dịch với biểu đồ 12 tháng |
| `TC-LANG-01` | Chuyển ngôn ngữ | Chuyển VI → EN → VI, giữ nguyên lớp đầu tiên |
