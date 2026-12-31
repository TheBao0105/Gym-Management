# GymPro – Selenium WebDriver và TestNG

Xem [Kế hoạch AT](TEST-PLAN.md) để chọn phạm vi và đọc tiêu chí đạt. Kiểm tra nhanh bằng `.\e2e\selenium\run.ps1 -Plan Smoke`. Khi trình diễn, dùng `.\e2e\selenium\run.ps1 -Plan Walkthrough`. Thêm `-Preview` để xem thứ tự trước khi mở Chrome.

Chạy riêng trên Windows với Java 25, Chrome, ChromeDriver cùng phiên bản chính, Selenium Java 4.35.0, TestNG 7.11.0 và Maven Dependency Plugin 3.8.1 đã có trong bộ nhớ đệm Maven. Dùng Maven Wrapper của dự án ở chế độ ngoại tuyến. Không thay đổi pom của backend.

## Chuẩn bị môi trường Selenium

Selenium chỉ chạy trên bản cài đặt cách ly có SQL Server `gym_management_e2e`, dữ liệu kiểm thử và tài khoản `@gympro.example` đã chuẩn bị sẵn. Ứng dụng không tự nạp dữ liệu mẫu. Trong tệp cục bộ `e2e/selenium/.env.e2e`, đặt `E2E_ADMIN_PASSWORD`, `E2E_EMPLOYEE_PASSWORD`, `E2E_TRAINER_PASSWORD` và `E2E_MEMBER_PASSWORD` theo các tài khoản của bộ thử. Không dùng thông tin đăng nhập thực.

Dùng bản Angular thông thường trên cổng 4200. Khởi động backend trên cổng 8081 với cấu hình riêng của máy kiểm thử. Ví dụ từ thư mục backend sau khi đóng gói.

```powershell
& "$env:JAVA_HOME/bin/java.exe" -jar .\target\gym-management-0.0.1-SNAPSHOT.jar `
  '--spring.datasource.url=jdbc:sqlserver://localhost:1433;databaseName=gym_management_e2e;encrypt=true;trustServerCertificate=true' `
  '--GYM_SEPAY_MODE=TEST' '--GYM_SEPAY_ENABLED=true' `
  '--GYM_SEPAY_BANK=MBBank' '--GYM_SEPAY_ACCOUNT=000000000123' `
  '--GYM_SEPAY_VA=' '--GYM_SEPAY_TEST_WEBHOOK_SECRET=selenium-isolated-test-only' `
  '--GYM_SEPAY_NGROK_DOMAIN=' '--GYM_SEPAY_RECONCILIATION_ENABLED=false' `
  '--app.gemini.api-key='
```

Trình chạy kiểm tra các đối số trước khi mở trình duyệt. Chế độ TEST hiển thị thông tin mô phỏng, không tạo QR ngân hàng, mở ngrok hay gọi API đối soát. Các ca PT cần gói có chứng từ đã xác minh như ứng dụng chính.

## Chạy kiểm thử

Từ thư mục gốc, chạy lệnh tương ứng trong PowerShell. Chrome chạy trong phiên ẩn danh và hiện cửa sổ trừ khi chọn `-Headless`. Chế độ Walkthrough có cửa sổ mặc định dừng 350 ms giữa các thao tác chính. Các chế độ khác chờ điều kiện giao diện, mặc định không thêm khoảng nghỉ. Tránh nhập liệu vào cửa sổ Selenium. Trình chạy tự đăng nhập bằng tài khoản mẫu và mở cửa sổ mới khi đổi vai trò.

```powershell
# Xem nhóm chức năng và mã ca
.\e2e\selenium\run.ps1 -List
# Chỉ chạy nhóm đặt lịch, gồm thao tác đặt và hủy
.\e2e\selenium\run.ps1 -Feature Booking
# Chạy một ca nhập thiếu email hội viên
.\e2e\selenium\run.ps1 -Case TC-MEM-03
# Nhiều nhóm hoặc nhiều mã ca
.\e2e\selenium\run.ps1 -Feature Login,Profile -DelayMs 1200
.\e2e\selenium\run.ps1 -Case TC-BOOK-02,TC-BOOK-03
# Thử bố cục và quyền điều hướng
.\e2e\selenium\run.ps1 -Feature Responsive,Permissions
# Thử chặn hai lớp cùng phòng, cùng HLV và đặt trùng giờ
.\e2e\selenium\run.ps1 -Case TC-SCH-04,TC-SCH-05,TC-BOOK-11
# 56 ca, không đặt chỗ và không quét thẻ tại quầy
.\e2e\selenium\run.ps1
# Chỉ chạy 35 luồng thêm, sửa, xóa, khóa hoặc hủy trên giao diện
.\e2e\selenium\run.ps1 -Crud
# 95 ca, bao gồm hoạt động có ghi lịch sử trên môi trường Selenium
.\e2e\selenium\run.ps1 -Flows
# Chạy ẩn để kiểm tra nhanh
.\e2e\selenium\run.ps1 -Flows -Headless
```

Khi chỉ định nhóm hoặc mã, chỉ chạy các ca đã chọn theo thứ tự trong bộ thử. TC-BOOK-01, TC-BOOK-13, TC-QR-04, TC-QR-01 và 35 ca thuộc bộ `-Crud` tự bật thao tác ghi lịch sử môi trường Selenium khi chọn trực tiếp hoặc qua các nhóm có mã này. Với TC-QR-04 và TC-QR-01, Selenium lấy ảnh thẻ qua giao diện hội viên trước khi mở phiên nhân viên. Các ca kiểm tra biểu mẫu mở hộp thoại và kiểm tra từ chối dữ liệu thiếu. Các ca này không tạo mới bản ghi hợp lệ. Có thể chỉnh thời gian dừng từ 0 đến 3000 ms. Tham số Headless mặc định đặt thời gian dừng bằng 0.

Nếu cần, truyền thêm `-ChromeDriver 'C:\duong-dan\chromedriver.exe'`. Tài khoản mẫu đọc mật khẩu từ e2e/selenium/.env.e2e. Bộ thử dùng giao diện tiếng Việt, tài khoản kiểm thử, lớp Yoga ngày mai còn chỗ, một lớp đầy, gói Standard của DEMO-01 còn hiệu lực và DEMO-19 hết hạn. Dữ liệu khác mẫu có thể làm ca thất bại.

3. Mở `target/run-*/testng/index.html` để xem báo cáo TestNG và `target/run-*/Report.md` để đối chiếu ảnh theo mã ca. TestNG thực thi tuần tự mỗi mã bằng một lượt gọi `@Test` từ `@DataProvider`. Ca thiếu tiền điều kiện được ghi SKIP trong TestNG và BLOCKED trong báo cáo ảnh. Nếu mất phiên Chrome, các ca chưa chạy được ghi SKIP trong TestNG và không có dòng kết quả trong Report.md. Mã thoát khác 0 khi kế hoạch chưa đạt đủ. Không chia sẻ tệp cấu hình, mã QR hoặc ảnh có thông tin thật.

### Đọc kết quả và chẩn đoán

- Mặc định, mỗi ca in một dòng gồm tiến độ, mã, trạng thái, thời gian và tên ca hoặc lý do dừng. Thêm `-Details` để hiện từng bước và cảnh báo CDP lặp lại, ví dụ `.\e2e\selenium\run.ps1 -Case TC-ROOM-01 -Details`.
- Trong `Report.md`, đối chiếu cột **Kịch bản và kết quả mong đợi** với **Thực tế**. Thông tin cũng được ghi vào Reporter output của TestNG. PASS xác nhận các điều kiện đã kiểm tra. Với ca nhập sai, việc từ chối đúng lý do mới là kết quả mong đợi.
- Mười ca biểu mẫu thiếu dữ liệu kiểm tra đúng nội dung thông báo tiếng Việt và biểu mẫu ban đầu vẫn mở. Một cảnh báo khác hoặc thông báo cũ còn trên trang không đủ để đạt. Khi chủ đích thay đổi lời thông báo, kiểm tra yêu cầu và bản dịch trước khi cập nhật điều kiện.
- Các nhãn **Gemini tắt**, **Đơn chờ thanh toán**, **Chỉ mở biểu mẫu** và **Ảnh PNG** nêu giới hạn phép thử. Không sử dụng số PASS của các ca này để kết luận đã kiểm chứng Gemini trực tiếp, chuyển tiền, hoàn tiền thật hoặc camera.
- Nếu mất phiên Chrome, ca đang thực thi ghi FAIL. Các mã chưa bắt đầu được tính riêng. Nếu TC-QR-01 bị chặn do quét lặp, kiểm tra lượt vào đang mở của DEMO-01 và đợi hết khoảng chặn 5 phút trước khi thử lại.

### Khi chạy lại sau khi bị gián đoạn

Chọn báo cáo đã dùng mã `TC-...`. Thêm `-SkipPassedFrom <đường-dẫn-Report.md>` vào cùng lệnh nếu chỉ muốn chạy các ca chưa đạt. Thêm `-Preview` để kiểm tra danh sách trước. Script xác minh cấu hình riêng của API trước khi chạy. Báo cáo nằm trong `target/run-*/Report.md`.

Nếu gặp thông báo `Cannot lock target/selenium.lock`, hãy kiểm tra cửa sổ đang chạy Selenium. Chỉ chạy một lượt trong cùng thư mục dự án để tránh ghi trùng dữ liệu. Tệp khóa có thể còn sau khi thoát. Hệ điều hành nhả khóa khi tiến trình đóng, không cần xóa tệp.

### Đọc đúng kết quả trên môi trường Selenium

Lệnh mặc định chạy 56 ca, `-Crud` chạy 35 ca và `-Flows` chạy 95 ca, gồm cả 35 ca CRUD. Khi lọc theo `-Case` hoặc `-Feature`, hãy xem các mã đã chọn và số dòng trong báo cáo. PASS chỉ xác nhận tiêu chí của từng ca đã chạy.

- TC-MBS-01 kiểm tra mã đơn, đăng ký vẫn chờ thanh toán và có thể hủy. TC-PAY-02 kiểm tra thiếu lựa chọn đăng ký. TC-PAY-01 lọc giao dịch thành công và kiểm tra không có thao tác hoàn tiền hay ghi giảm mới. TC-PAY-03 kiểm tra bộ lọc đối soát và lịch sử hoàn tiền. Các ca này chưa xác minh giao dịch SePay thành công.
- Khi Gemini tắt, TC-AI-01 đối chiếu lớp Yoga ngày mai và nguồn Lịch lớp. TC-REG-04 đối chiếu BMI 22,5 với hồ sơ 170 cm, 65 kg và kiểm tra hội thoại vẫn trống sau khi xóa rồi tải lại trang.

Trên Windows, `run.ps1` sử dụng UTF-8 khi Java chạy và khôi phục bảng mã đầu ra sau đó. Để kiểm tra nhanh phần tiếng Việt và mã đơn, chạy `.\e2e\selenium\run.ps1 -Case TC-AI-01,TC-MBS-01,TC-REG-04 -Headless`.

### Danh mục 95 ca theo chức năng

Mã `TC-<chức năng>-<số thứ tự>` dùng thống nhất cho `-Case`, TestNG, ảnh và báo cáo. Số thứ tự bắt đầu từ 01 trong từng nhóm. Ví dụ `TC-EMP-02` là ca thứ hai của quản lý nhân viên. Tên nhóm `-Feature` vẫn dùng như trước và có thể chọn ca thuộc nhiều chức năng.

Cột phạm vi cho biết ca nằm trong bộ mặc định (56 ca), bộ `-Crud` (35 ca) hoặc bốn ca mở rộng khác. `-Plan Regression` chạy cả ba phạm vi.

| Mã ca | Chức năng | Kịch bản và tiêu chí | Phạm vi |
|---|---|---|---|
| `TC-AUTH-01` | Đăng nhập và đăng xuất | Từ chối mật khẩu sai | Mặc định |
| `TC-AUTH-02` | Đăng nhập và đăng xuất | Đăng nhập thiếu dữ liệu | Mặc định |
| `TC-AUTH-03` | Đăng nhập và đăng xuất | Đăng nhập MEMBER và kiểm tra mã hồ sơ | Mặc định |
| `TC-AUTH-04` | Đăng nhập và đăng xuất | Đăng xuất rồi truy cập lại hồ sơ phải về đăng nhập | Mặc định |
| `TC-REG-01` | Đăng ký tài khoản hội viên | Từ chối đăng ký trùng email mẫu | Mặc định |
| `TC-REG-02` | Đăng ký tài khoản hội viên | Đăng ký thiếu dữ liệu | Mặc định |
| `TC-REG-03` | Đăng ký tài khoản hội viên | Đăng ký từ chối mật khẩu 5 ký tự | Mặc định |
| `TC-REG-04` | Đăng ký tài khoản hội viên | Đăng ký mới, lưu chiều cao và cân nặng, đổi mật khẩu, đăng nhập lại, kiểm tra chưa hiển thị QR và xóa hội thoại thử | CRUD |
| `TC-PERM-01` | Phân quyền truy cập | Khách mở trang quản trị phải về đăng nhập | Mặc định |
| `TC-PERM-02` | Phân quyền truy cập | Khách bị chặn tại /portal/payment /portal/profile /portal/my-qr /ai-coach | Mặc định |
| `TC-PERM-03` | Phân quyền truy cập | Chuyển hướng hội viên khỏi báo cáo quản trị | Mặc định |
| `TC-PERM-04` | Phân quyền truy cập | Hội viên bị chặn tại /admin/accounts /admin/staff /admin/dashboard | Mặc định |
| `TC-PERM-05` | Phân quyền truy cập | Hội viên bị chặn tại /admin/payments /admin/packages /admin/memberships /admin/members | Mặc định |
| `TC-PERM-06` | Phân quyền truy cập | Hội viên bị chặn tại /admin/rooms /admin/trainers /admin/schedule /admin/bookings /admin/qr-checkin | Mặc định |
| `TC-PERM-07` | Phân quyền truy cập | Nhân viên bị chuyển hướng khỏi trang tài khoản | Mặc định |
| `TC-PERM-08` | Phân quyền truy cập | Nhân viên bị chặn tại /admin/staff /admin/reports | Mặc định |
| `TC-PERM-09` | Phân quyền truy cập | Nhân viên bị chặn tại /portal/dashboard /portal/booking /portal/history /portal/workout-history /portal/profile /portal/my-qr /portal/payment | Mặc định |
| `TC-PERM-10` | Phân quyền truy cập | Quản trị viên bị chặn tại /portal/workout-history | Mặc định |
| `TC-PROF-01` | Hồ sơ và mật khẩu cá nhân | Hồ sơ đúng tài khoản, có trường chiều cao và cân nặng | Mặc định |
| `TC-PROF-02` | Hồ sơ và mật khẩu cá nhân | Từ chối đổi mật khẩu khi mật khẩu hiện tại sai | Mặc định |
| `TC-PROF-03` | Hồ sơ và mật khẩu cá nhân | Đổi mật khẩu ngắn hơn 6 ký tự | Mặc định |
| `TC-PROF-04` | Hồ sơ và mật khẩu cá nhân | Đổi mật khẩu với xác nhận khác nhau | Mặc định |
| `TC-PROF-05` | Hồ sơ và mật khẩu cá nhân | Hồ sơ ở chiều rộng 390 px không tràn trang | Mặc định |
| `TC-ACC-01` | Quản lý tài khoản | Tạo, sửa tên và xác nhận trạng thái đã khóa | CRUD |
| `TC-ACC-02` | Quản lý tài khoản | Bảng tài khoản hiển thị người dùng mẫu | Mặc định |
| `TC-ACC-03` | Quản lý tài khoản | Thiếu họ tên tài khoản | Mặc định |
| `TC-ACC-04` | Quản lý tài khoản | Đổi sang MEMBER, tra cứu hồ sơ vừa tạo, khóa và mở khóa tài khoản | CRUD |
| `TC-ACC-05` | Quản lý tài khoản | Chặn tạo tài khoản trùng email hội viên mẫu | CRUD |
| `TC-EMP-01` | Quản lý nhân viên | Thêm, sửa họ tên, cho nghỉ việc và chọn khóa tài khoản liên kết | CRUD |
| `TC-EMP-02` | Quản lý nhân viên | Tìm chính xác mã DEMO-STAFF bằng ô tìm kiếm trong danh sách nhân viên | Mặc định |
| `TC-EMP-03` | Quản lý nhân viên | Thiếu email nhân viên | Mặc định |
| `TC-EMP-04` | Quản lý nhân viên | Nhân viên nghỉ phép rồi trở lại | CRUD |
| `TC-MEM-01` | Quản lý hội viên | Tạo, đối chiếu tên trên thẻ QR, sửa tên, ngừng hoạt động và chọn khóa tài khoản | CRUD |
| `TC-MEM-02` | Quản lý hội viên | Tìm DEMO-01 theo mã và DEMO-13 theo tên tiếng Việt | Mặc định |
| `TC-MEM-03` | Quản lý hội viên | Thiếu email hội viên | Mặc định |
| `TC-MEM-04` | Quản lý hội viên | Kích hoạt lại hồ sơ hội viên | CRUD |
| `TC-PKG-01` | Danh mục gói tập | Thêm, đổi tên, ngừng bán, xóa và tìm lại | CRUD |
| `TC-PKG-02` | Danh mục gói tập | Danh mục hiển thị giá gói Standard | Mặc định |
| `TC-PKG-03` | Danh mục gói tập | Thiếu mã gói | Mặc định |
| `TC-PKG-04` | Danh mục gói tập | Từ chối trùng mã gói | CRUD |
| `TC-PKG-05` | Danh mục gói tập | Từ chối giá gốc thấp hơn giá bán | CRUD |
| `TC-MBS-01` | Đăng ký, gia hạn và hủy gói | Tạo đơn hộ, hội viên xác nhận, kiểm tra trạng thái chờ thanh toán, mã mô phỏng SePay và hủy đăng ký | CRUD |
| `TC-MBS-02` | Đăng ký, gia hạn và hủy gói | Hiển thị gói đang hiệu lực và bảng giá có gói Standard | Mặc định |
| `TC-MBS-03` | Đăng ký, gia hạn và hủy gói | Chưa chọn hội viên và gói | Mặc định |
| `TC-MBS-04` | Đăng ký, gia hạn và hủy gói | Chặn đăng ký thứ hai khi chờ hội viên xác nhận | CRUD |
| `TC-MBS-05` | Đăng ký, gia hạn và hủy gói | Gia hạn gói hết hạn của DEMO-19, hủy đơn chờ và giữ gói cũ | CRUD |
| `TC-MBS-06` | Đăng ký, gia hạn và hủy gói | Hội viên xem và xác nhận đăng ký gói Standard. Kiểm tra mã đơn và đơn chờ sau tải lại. Quản trị viên hủy đúng đơn thử | CRUD |
| `TC-PAY-01` | Thanh toán | Không tạo hoàn tiền hoặc ghi giảm thủ công trên giao dịch đã thu | Mặc định |
| `TC-PAY-02` | Thanh toán | Không tạo QR khi chưa chọn đăng ký | Mặc định |
| `TC-PAY-03` | Thanh toán | Giữ bộ lọc trạng thái thu, đối soát và lịch sử hoàn tiền | Mặc định |
| `TC-ROOM-01` | Quản lý phòng tập | Thêm, sửa tên, chuyển sang bảo trì, xóa và tìm lại | CRUD |
| `TC-ROOM-02` | Quản lý phòng tập | Tra cứu phòng Studio Group-X | Mặc định |
| `TC-ROOM-03` | Quản lý phòng tập | Thiếu mã phòng | Mặc định |
| `TC-ROOM-04` | Quản lý phòng tập | Từ chối trùng mã phòng | CRUD |
| `TC-ROOM-05` | Quản lý phòng tập | Chặn xóa phòng có lịch | CRUD |
| `TC-ROOM-06` | Quản lý phòng tập | Từ chối sức chứa phòng bằng 0 | CRUD |
| `TC-TRN-01` | Quản lý huấn luyện viên | Thêm, sửa tên, chuyển sang nghỉ phép, xóa và tìm lại | CRUD |
| `TC-TRN-02` | Quản lý huấn luyện viên | Tra cứu huấn luyện viên của lớp Yoga | Mặc định |
| `TC-TRN-03` | Quản lý huấn luyện viên | Thiếu mã huấn luyện viên | Mặc định |
| `TC-TRN-04` | Quản lý huấn luyện viên | Từ chối trùng mã HLV | CRUD |
| `TC-TRN-05` | Quản lý huấn luyện viên | Chặn xóa HLV có lịch sắp diễn ra | CRUD |
| `TC-SCH-01` | Xếp và hủy lịch lớp | Tạo lớp với phòng riêng, sửa tên và sức chứa, hủy lớp rồi xóa phòng | CRUD |
| `TC-SCH-02` | Xếp và hủy lịch lớp | Lịch lớp có tên lớp và phòng được xếp | Mặc định |
| `TC-SCH-03` | Xếp và hủy lịch lớp | Từ chối xếp lớp khi chưa chọn phòng | Mặc định |
| `TC-SCH-04` | Xếp và hủy lịch lớp | Trùng phòng cùng giờ | CRUD |
| `TC-SCH-05` | Xếp và hủy lịch lớp | Trùng HLV giữa hai phòng, ngăn xếp PT chưa liên kết | CRUD |
| `TC-SCH-06` | Xếp và hủy lịch lớp | Lớp vượt sức chứa phòng | CRUD |
| `TC-SCH-07` | Xếp và hủy lịch lớp | Hủy lớp đồng thời hủy lượt đặt | CRUD |
| `TC-SCH-08` | Tập riêng với PT | Liên kết tài khoản TRAINER, chặn đơn giá âm, tạo 4 buổi theo tuần, chặn chuỗi PT trùng giờ ở phòng khác, DEMO-01 đặt bằng lượt kèm gói. Kiểm tra ba phiên ADMIN, EMPLOYEE và TRAINER đang mở tự cập nhật số chỗ trong 8 giây mà không tải lại trang. Kiểm tra danh sách người đặt, quyền PT, đơn giá đã lưu và tiền công bằng 0 khi buổi chưa hoàn thành. Hủy và kiểm tra trả lượt. | CRUD |
| `TC-BOOK-01` | Đặt chỗ, hủy và điểm danh | Đặt lớp Yoga và hủy chính lượt vừa tạo | Mở rộng |
| `TC-BOOK-02` | Đặt chỗ, hủy và điểm danh | Lớp nhóm đầy chỉ cho vào hoặc rời danh sách chờ, lớp còn chỗ cho đặt | Mặc định |
| `TC-BOOK-03` | Đặt chỗ, hủy và điểm danh | Mở xác nhận rồi đóng, giữ nguyên số chỗ | Mặc định |
| `TC-BOOK-04` | Đặt chỗ, hủy và điểm danh | Đặt lịch ở chiều rộng 768 px không tràn trang | Mặc định |
| `TC-BOOK-05` | Đặt chỗ, hủy và điểm danh | Thiếu lớp và hội viên | Mặc định |
| `TC-BOOK-06` | Đặt chỗ, hủy và điểm danh | Đặt hộ trên lớp thử, hủy lượt đặt, kiểm tra số chỗ, hủy lớp và xóa phòng | CRUD |
| `TC-BOOK-07` | Đặt chỗ, hủy và điểm danh | Từ chối đặt hộ khi hết hạn | CRUD |
| `TC-BOOK-08` | Đặt chỗ, hủy và điểm danh | Từ chối đặt hai lần và giữ nguyên 1/8 chỗ | CRUD |
| `TC-BOOK-09` | Đặt chỗ, hủy và điểm danh | Chặn điểm danh trước giờ, đợi lớp kết thúc rồi ghi nhận đã tham gia | CRUD |
| `TC-BOOK-10` | Đặt chỗ, hủy và điểm danh | Chặn điểm danh trước giờ, đợi lớp kết thúc rồi ghi nhận vắng mặt | CRUD |
| `TC-BOOK-11` | Đặt chỗ, hủy và điểm danh | Từ chối đặt hai lớp trùng giờ | CRUD |
| `TC-BOOK-12` | Đặt chỗ, hủy và điểm danh | Từ chối đặt vượt chỗ cuối cùng và giữ nguyên 1/1 chỗ | CRUD |
| `TC-BOOK-13` | Đồng bộ bốn vai trò | Dùng member01, trainer, admin và staff. Kiểm tra tìm tên, đặt và hủy buổi PT thực hành lúc 14 giờ ngày mai, đối chiếu mã đặt, danh sách HLV và lượt PT hoàn lại. Cần DEMO-01 còn lượt và buổi trống. | Mở rộng |
| `TC-QR-01` | Thẻ QR và kiểm soát ra vào | Quét PNG hợp lệ, chặn quét trùng và ghi giờ ra | Mở rộng |
| `TC-QR-02` | Thẻ QR và kiểm soát ra vào | Thẻ DEMO-01 có ảnh PNG | Mặc định |
| `TC-QR-03` | Thẻ QR và kiểm soát ra vào | Thẻ DEMO-19 có ảnh PNG | Mặc định |
| `TC-QR-04` | Thẻ QR và kiểm soát ra vào | Quét PNG DEMO-19 hết hạn phải bị từ chối | Mở rộng |
| `TC-QR-05` | Thẻ QR và kiểm soát ra vào | Lịch sử tập hiển thị lượt đã ra về | Mặc định |
| `TC-AI-01` | Trợ lý AI Coach | Lịch Yoga và nguồn tham khảo khi Gemini tắt | Mặc định |
| `TC-DASH-01` | Trang tổng quan quản trị | Trang tổng quan có chỉ số hội viên và doanh thu | Mặc định |
| `TC-DASH-02` | Trang tổng quan quản trị | Tên hiển thị quản trị viên đúng dấu tiếng Việt | Mặc định |
| `TC-RPT-01` | Báo cáo doanh thu | Báo cáo doanh thu chuyển từ 6 sang 12 tháng | Mặc định |
| `TC-RPT-02` | Báo cáo doanh thu | Đối chiếu tổng doanh thu và số giao dịch với biểu đồ 3 tháng | Mặc định |
| `TC-RPT-03` | Báo cáo doanh thu | Đối chiếu tổng doanh thu và số giao dịch với biểu đồ 6 tháng | Mặc định |
| `TC-RPT-04` | Báo cáo doanh thu | Đối chiếu tổng doanh thu và số giao dịch với biểu đồ 12 tháng | Mặc định |
| `TC-LANG-01` | Chuyển ngôn ngữ | Chuyển VI → EN → VI, giữ nguyên lớp đầu tiên | Mặc định |

Chạy một phiên Selenium tại một thời điểm. TC-BOOK-09 và TC-BOOK-10 đợi thời gian thực để lớp một phút kết thúc. Mỗi ca có thể mất khoảng ba phút. TC-BOOK-07 đến TC-BOOK-12 và TC-SCH-07 dùng hội viên mẫu trên lớp riêng, có thể để lại lịch sử điểm danh. TC-BOOK-12 dùng DEMO-06 còn hạn và trống lịch để kiểm tra lớp đầy. DEMO-02 đã đặt Yoga cùng giờ. TC-MBS-05 yêu cầu DEMO-19 đã hết hạn và chưa có đơn chờ. Nếu đã có đơn chờ, ca này báo BLOCKED để tránh thao tác nhầm. TC-MBS-05 chỉ xác nhận việc tạo và hủy đơn gia hạn.

### Thực hành theo hạng gói

Ca PT cần hội viên có quyền đặt lịch, buổi còn lại và huấn luyện viên phù hợp với gói tập. Giao dịch mẫu chưa xác minh không cấp quyền PT.

Selenium nhập dữ liệu và bấm nút trên Chrome. Mỗi lần chạy dùng mã riêng. Các ca quản trị tải lại trang và tra cứu mã để kiểm tra dữ liệu đã lưu. Ảnh theo bước nằm cạnh báo cáo. Các hồ sơ đã khóa, lịch đã hủy và lịch sử có thể còn lại trong môi trường Selenium. Nếu bị gián đoạn, dùng mã trong nhật ký để kiểm tra bản ghi thử trước khi dọn. Các nhóm có chung mã ca chỉ chạy mã đó một lần.

Chế độ Flows tạo rồi hủy lượt đặt Yoga của DEMO-01, quét ảnh QR của hai hội viên, thử quét lặp và ghi giờ ra. Các bản ghi lịch sử vẫn còn. Chờ hơn 5 phút sau lượt vào thành công trước khi chạy lại. Nếu bị gián đoạn, kiểm tra lịch sử của DEMO-01 trước khi thử tiếp. Các lần đăng nhập có thể cập nhật thời điểm đăng nhập và thông tin phiên.

Kiểm tra chuyển hướng không thay thế kiểm tra phân quyền API. Không thực hiện thanh toán thật, hoàn tiền, gọi Gemini thật hoặc quét webcam. Cảnh báo CDP của Chrome mới không ảnh hưởng các thao tác WebDriver chuẩn trong lần chạy 15/12/2026.
