# Kế hoạch kiểm thử Chương 4

## Chọn phạm vi

Chạy từ thư mục gốc sau khi kiểm tra [điều kiện môi trường](README.md). Thêm `-Preview` để xem thứ tự mà không tạo DB hoặc mở Chrome.

| Mục tiêu | Lệnh PowerShell | Số ca giao diện |
|---|---|---:|
| Kiểm tra nhanh | `.\e2e\selenium\run.ps1 -Plan Smoke -Headless` | 6 |
| Trình diễn từng bước | `.\e2e\selenium\run.ps1 -Plan Walkthrough` | 8 |
| Chốt báo cáo | `.\e2e\selenium\run.ps1 -Plan Regression -Headless` | 95 |

Hai nhóm đầu dùng lại mã trong Regression. Không cộng dồn kết quả. Xem [lệnh kiểm thử backend và frontend](../../README.md#tests) để kiểm tra các tầng còn lại.

## Ví dụ thiết kế ca hộp đen

| Kỹ thuật | Dữ liệu đầu vào | Kết quả cần quan sát |
|---|---|---|
| Phân vùng tương đương | TC-AUTH-01, 02, 03 với mật khẩu sai, biểu mẫu thiếu và tài khoản hợp lệ | Từ chối hai nhóm không hợp lệ. Đăng nhập đúng chỉ hiển thị hồ sơ của tài khoản đó. |
| Giá trị biên | TC-BOOK-02 và TC-BOOK-12 với một chỗ cuối cùng hoặc hết chỗ | Cho đặt khi còn một chỗ. Khi đầy chỉ cho chờ, đặt hộ bị từ chối và không tăng số chỗ. |
| Bảng quyết định | TC-MBS-02 theo quyền đặt lịch của từng loại gói | Gói tự tập không đặt lịch. Nâng cao xem lớp nhóm. Gói PT riêng chỉ xem PT. VIP xem cả hai. |

## Trình diễn

| Bước | Vai trò | Mã | Điều cần quan sát |
|---|---|---|---|
| 1 | Hội viên | TC-AUTH-03 | Đăng nhập và nhận diện DEMO-01 |
| 2 | Hội viên | TC-MBS-02 | Gói tập đang hiệu lực và bảng giá |
| 3 | Hội viên | TC-BOOK-01 | Đặt Yoga, tìm đúng lượt vừa tạo trong lịch sử, hủy và xác nhận kết quả |
| 4 | Hội viên | TC-QR-02 | Đọc ảnh thẻ của chính DEMO-01 |
| 5 | Nhân viên | TC-QR-01 | Dùng ảnh thẻ vừa lấy, ghi giờ vào, chặn quét lặp, xác nhận tự tập và ghi giờ ra |
| 6 | Quản trị viên | TC-DASH-01 | Mở tổng quan hội viên và doanh thu |
| 7 | Quản trị viên | TC-ROOM-01 | Thêm phòng thử, sửa tên, chuyển bảo trì, xóa và tìm lại |
| 8 | Quản trị viên | TC-RPT-01 | Kiểm tra báo cáo theo kỳ, kết thúc trên trang thống kê |

## Đọc kết quả

- Đối chiếu từng mã trong `Report.md` với [danh mục ca](README.md). PASS nghĩa là các điều kiện mong đợi đã đúng, kể cả khi hệ thống từ chối một yêu cầu sai.
- FAIL là kết quả sai hoặc lỗi khi thực hiện. BLOCKED là thiếu điều kiện để kiểm tra. Chỉ kết luận đạt khi toàn bộ mã dự kiến đã chạy và đều PASS.
- Khi chẩn đoán, dùng `-Case` hoặc `-SkipPassedFrom <đường dẫn Report.md>` để chọn lại ca chưa đạt. Mỗi lần chạy có DB và báo cáo mới. Chạy lại Regression trên cùng phiên bản để chốt kết quả.
- TC-BOOK-09 và TC-BOOK-10 phải chờ lớp kết thúc theo đồng hồ thật. Tổng thời gian của các ca bao gồm thao tác và chờ trình duyệt. Đánh giá tốc độ API cần đo riêng.
