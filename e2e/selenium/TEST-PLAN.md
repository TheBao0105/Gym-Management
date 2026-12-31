# Kế hoạch kiểm thử tự động GymPro

**Mục tiêu** là kiểm tra luồng đang thay đổi trong một lượt ngắn, giữ một lộ trình riêng để trình diễn và dùng toàn bộ bộ thử khi cần kết luận hồi quy. Chạy lệnh từ thư mục gốc bằng PowerShell. Chỉ chọn một dòng phù hợp mỗi lần.

| Khi nào | Lệnh | Phạm vi |
|---|---|---|
| Sau khi sửa giao diện hoặc trước khi trình diễn | `.\e2e\selenium\run.ps1 -Plan Smoke` | 6 ca đọc dữ liệu chính |
| Trình diễn cho GVHD, hội đồng | `.\e2e\selenium\run.ps1 -Plan Walkthrough` | 8 ca, ba vai trò, có ghi dữ liệu thử |
| Sửa một chức năng | `.\e2e\selenium\run.ps1 -Feature Booking` | Chỉ các ca đặt lịch. Dùng `-List` để chọn nhóm khác |
| Kiểm tra một lỗi cụ thể | `.\e2e\selenium\run.ps1 -Case TC-ACC-04` | Một ca đổi vai trò, khóa và mở khóa tài khoản thử |
| Trước khi chốt báo cáo hoặc sau thay đổi liên phân hệ | `.\e2e\selenium\run.ps1 -Plan Regression -Headless` | 95 ca. Tương đương `-Flows -Headless` |

Thêm `-Preview` vào lệnh để xem thứ tự, số ca và việc ghi dữ liệu. Tùy chọn này không mở Chrome hay khởi động máy chủ. Dùng `-DelayMs 0` để bỏ thời gian nghỉ khi trình diễn. Trình chạy vẫn chờ phần tử và kết quả cần kiểm tra.

## 1. Chuẩn bị

- Người chạy kiểm tra Java 25, Chrome, ChromeDriver, `e2e/selenium/.env.e2e` và SQL Server theo [hướng dẫn chạy Selenium](README.md). Chỉ dùng dữ liệu giả trong `gym_management_e2e`.
- Smoke cần tài khoản hội viên DEMO-01, nhân viên, quản trị viên, gói Standard và danh sách có cả lớp đầy lẫn lớp còn chỗ.
- Walkthrough cần thêm lớp Yoga buổi sáng ngày mai còn chỗ và DEMO-01 đủ điều kiện vào phòng. Nếu vừa check-in thành công, chờ qua 5 phút từ lần vào trước khi chạy TC-QR-01. Nếu bị gián đoạn, kiểm tra lượt đặt và trạng thái đang tập trước khi chạy lại.
- Regression cần DEMO-06 còn hạn, trống lịch lúc 08 giờ ngày mai và một hội viên hết hạn chưa có đơn chờ (DEMO-19). Xem điều kiện và mã ca trong [danh mục kiểm thử](README.md).

## 2. Smoke — kiểm tra nhanh

| Vai trò | Thứ tự | Tiêu chí |
|---|---|---|
| Hội viên | TC-AUTH-03 → TC-MBS-02 → TC-BOOK-02 | Đúng chủ hồ sơ, gói đang hiệu lực, nút đặt phản ánh số chỗ |
| Nhân viên | TC-MEM-02 | Tìm DEMO-01 theo mã và DEMO-13 theo tên tiếng Việt |
| Quản trị viên | TC-DASH-01 → TC-RPT-01 | Dashboard có chỉ số, báo cáo chuyển từ kỳ 6 tháng sang 12 tháng |

Nếu một bước thất bại, mở ảnh và chạy lại đúng mã ca trước khi chuyển sang kiểm thử rộng hơn.

## 3. Walkthrough — một lượt từ hội viên đến quản trị

| Bước | Vai trò | Mã | Điều cần quan sát |
|---|---|---|---|
| 1 | Hội viên | TC-AUTH-03 | Đăng nhập và nhận diện DEMO-01 |
| 2 | Hội viên | TC-MBS-02 | Gói tập đang hiệu lực và bảng giá |
| 3 | Hội viên | TC-BOOK-01 | Đặt Yoga, tìm đúng lượt vừa tạo trong lịch sử, hủy và xác nhận kết quả |
| 4 | Hội viên | TC-QR-02 | Đọc ảnh thẻ của chính DEMO-01 |
| 5 | Nhân viên | TC-QR-01 | Dùng ảnh thẻ vừa lấy, ghi giờ vào, chặn quét lặp và ghi giờ ra |
| 6 | Quản trị viên | TC-DASH-01 | Mở tổng quan hội viên và doanh thu |
| 7 | Quản trị viên | TC-ROOM-01 | Thêm phòng thử, sửa tên, chuyển bảo trì, xóa và tìm lại |
| 8 | Quản trị viên | TC-RPT-01 | Kiểm tra báo cáo theo kỳ, kết thúc trên trang thống kê |

Walkthrough không chạy lại các biến thể sai dữ liệu của cùng chức năng. Thao tác đọc lại sau khi lưu giúp xác nhận dữ liệu tồn tại sau khi tải trang. Lịch sử đặt, hủy và check-in vẫn còn trong môi trường Selenium.

## 4. Regression — kiểm tra đầy đủ

1. Khách và hội viên. Kiểm tra đăng ký, đăng nhập, quyền truy cập, hồ sơ, thiết bị mô phỏng, đặt lớp, AI và thẻ QR. Hoàn thành các ca của DEMO-01 trước khi chuyển sang thẻ hết hạn.
2. Nhân viên. Kiểm tra giới hạn quyền, tra cứu và check-in trong cùng phiên.
3. Quản trị viên. Đi theo từng phân hệ từ tài khoản, nhân sự, hội viên, phòng, HLV, gói đến lịch lớp, đặt lịch, đăng ký, thanh toán và báo cáo. Gom biểu mẫu sai, luồng thành công và ngoại lệ trong cùng phân hệ.
4. TC-REG-04 và TC-MBS-06. Chạy cuối vì hai ca tự tạo hội viên, đổi tài khoản và trở lại quản trị để dọn dữ liệu.

TestNG chạy mỗi mã một lần dù thuộc nhiều nhóm. Lệnh `-Plan Regression -Preview` hiển thị thứ tự chính xác theo cấu hình hiện hành. Ngân hàng thật, Gemini thật và webcam nằm ngoài phạm vi Selenium trên dữ liệu môi trường Selenium.

## 5. Khi bị ngắt hoặc gặp lỗi

Giữ nguyên kế hoạch, dữ liệu và phiên bản cần kiểm tra. Chọn đúng báo cáo gốc có mã `TC-...`. Các báo cáo trước khi đổi mã được giữ làm minh chứng lịch sử. Ví dụ dưới đây dùng tệp gần nhất, hãy kiểm tra đường dẫn và kế hoạch trước khi chạy tiếp.

```powershell
$report = (Get-ChildItem .\e2e\selenium\target\run-*\Report.md | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
Get-Content -LiteralPath $report -Encoding UTF8 -TotalCount 5
.\e2e\selenium\run.ps1 -Plan Regression -SkipPassedFrom $report -Preview
.\e2e\selenium\run.ps1 -Plan Regression -SkipPassedFrom $report -Headless
```

Script bỏ qua mã PASS trong tệp được chọn và chạy các mã FAIL, BLOCKED hoặc chưa có kết quả thuộc kế hoạch yêu cầu. Bước chuẩn bị cần thiết như đăng nhập và lấy thẻ QR vẫn được thực hiện. Lượt chạy tiếp có báo cáo riêng. Nếu thay đổi mã nguồn hoặc dữ liệu có thể ảnh hưởng kết quả cũ, chạy lại phạm vi liên quan thay vì dùng kết quả cũ.

## 6. Tiêu chí kết thúc

Mở `e2e/selenium/target/run-*/Report.md`. Đối chiếu số ca đã chạy với số ca dự kiến và kiểm tra từng mã. Một kế hoạch đạt khi tất cả mã dự kiến đều PASS, không có FAIL, BLOCKED hoặc ca chưa chạy. Ghi lại mã lỗi, bước, kết quả thực tế và ảnh đã che thông tin. Kết quả Smoke, Walkthrough và Regression có mã trùng nhau, không cộng dồn vào tổng số ca của Chương 4.
