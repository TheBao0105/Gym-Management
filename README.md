# GymPro – Quản lý phòng tập

Spring Boot, Angular và SQL Server. Hệ thống quản lý hội viên, gói tập, lịch lớp, PT, check-in QR, thanh toán và báo cáo tại một phòng tập.

## Đăng nhập và đăng ký

Xem [trang chủ](http://localhost:4200/) hoặc [bảng giá](http://localhost:4200/packages) trước khi đăng ký. Sau khi chọn gói, hội viên đăng nhập hoặc tạo tài khoản, kiểm tra lại giá và xác nhận trước khi thanh toán. Không ghi mật khẩu hoặc token vào tài liệu và mã nguồn.

Trong **Tài khoản & Cài đặt**, Admin chọn **Đặt mật khẩu** ở dòng nhân viên, PT hoặc hội viên đang hoạt động. Kiểm tra email, nhập mật khẩu mới hai lần và lưu. Admin và nhân viên tự đổi mật khẩu trong **Hồ sơ & Đổi mật khẩu** bằng mật khẩu hiện tại. PT và hội viên tự đổi trong hồ sơ cá nhân. Mỗi thay đổi chỉ áp dụng cho tài khoản trong môi trường đang đăng nhập.

Khi quên mật khẩu, quản trị viên xác minh tại quầy rồi chọn **Tài khoản → Cấp mã đặt lại** cho người dùng khác. Người dùng chọn **Quên mật khẩu?** và nhập email, mã một lần cùng mật khẩu mới trong 10 phút.

## Hạng gói và đặt lịch

| Hạng đang bán | Quyền sử dụng |
| --- | --- |
| SELF | Tự tập ở sàn gym. |
| STANDARD | Tự tập và đặt lớp nhóm trong các phòng phù hợp. |
| PREMIUM | Tự tập, đặt lớp nhóm và đặt PT theo số buổi của gói. |
| PT_ONLY | Đặt PT theo số buổi đã mua. Vào từ 30 phút trước giờ hẹn đến trước khi kết thúc buổi PT, trong giờ mở cửa. |

Phòng tập mở cửa 06:00–22:00. Chỉ hội viên đứng tên được sử dụng gói. Các hợp đồng BASIC, SILVER, GOLD và DIAMOND cũ vẫn lưu lịch sử. Mỗi hội viên đăng ký một gói và chỉ đăng ký lại khi gói cũ đã hết hạn hoặc đã hủy. Gói từ 90 ngày có thể bảo lưu một lần, tối đa 30 ngày. Admin kiểm tra lượt vào và lịch tập trước khi duyệt. Hạn gói được kéo dài đúng số ngày bảo lưu.

Tại quầy, quét thẻ hội viên để check-in và đóng lượt khi hội viên ra về. Hệ thống nhắc lịch trước 60 phút. Khi lớp nhóm có chỗ trống, người trong danh sách chờ nhận thông báo và tự đặt. Hủy miễn phí khi còn hơn 2 giờ. Trong 2 giờ cuối, hội viên không thể tự hủy lớp nhóm. Hủy PT sát giờ hoặc vắng không lý do mất một buổi. Nếu HLV vắng, Admin trả buổi và không tính công.

Lịch PT yêu cầu gói phù hợp với phòng và HLV, còn hạn và còn lượt đã xác minh. HLV cần có tài khoản hoạt động và đơn giá buổi tập. Khi ca kết thúc và hội viên đã check-in, HLV xác nhận đã dạy. Nhân viên thực hiện check-out rồi xác nhận buổi PT tại QR Check-in để hệ thống chốt buổi và ghi nhận tiền công. Nếu HLV báo muộn, nhân viên vẫn có thể check-out trước. Chỉ thống kê công đã xác nhận theo đơn giá khi đặt. Lương được thanh toán bên ngoài hệ thống.

Khi tự nguyện hủy gói, hội viên gửi yêu cầu trong **Gói tập và thanh toán**. Chỉ Admin duyệt hoặc từ chối. Phí đã thanh toán không được hoàn lại. Khi bật đối soát SePay tùy chọn, Admin có thể tra cứu giao dịch trong mục **Thanh toán**. Không tạo phiếu hoàn tiền, hoàn giả lập hoặc ghi giảm mới. Chứng từ cũ được giữ lại. Thực thu vẫn trừ các khoản hoàn thật đã xác nhận và ghi giảm lịch sử.

## Khởi chạy

Cần JDK 25 (`JAVA_HOME`), Node.js 24, npm 11 và SQL Server. Chạy các khối lệnh PowerShell từ thư mục gốc.

1. Tạo hai database SQL Server riêng `gym_management_sandbox` (TEST) và `gym_management` (LIVE). Cấp quyền chạy Flyway và đọc ghi dữ liệu cho tài khoản ứng dụng.
2. Nếu chưa có `backend/.env`, sao chép [tệp mẫu](backend/.env.example) thành `backend/.env`. Điền `GYM_TEST_DB_URL`, `DB_URL` (LIVE), `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `ADMIN_EMAIL` và `ADMIN_PASSWORD`. Cấu hình SePay theo mục bên dưới. Gemini là tùy chọn.
3. Với database mới, ứng dụng chỉ tạo ADMIN khi chưa có quản trị viên. Tạo các tài khoản còn lại trong **Tài khoản**. Với TRAINER, liên kết tài khoản với hồ sơ huấn luyện viên trong **Quản lý PT**. Đổi `ADMIN_PASSWORD` trong tệp cấu hình không thay đổi tài khoản đã có.

**Backend** tự chạy Flyway khi khởi động. Kiểm tra [trạng thái API](http://localhost:8081/api/health).

```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

**Frontend** chạy trong cửa sổ PowerShell thứ hai.

```powershell
Set-Location .\frontend
npm.cmd ci  # Chỉ cần khi cài mới hoặc khi package-lock.json thay đổi
npm.cmd start
```

## Thanh toán SePay

`GYM_SEPAY_MODE` chọn database cho toàn bộ backend, kể cả khi `GYM_SEPAY_ENABLED=false`. Mặc định là `TEST` và tắt thanh toán. Giữ riêng hai database và hai khóa HMAC. Hồ sơ Spring `live` không bật thanh toán thật. Khi đổi chế độ, khởi động lại backend rồi đăng nhập lại vào đúng môi trường.

| Chế độ | URL SQL Server | Khóa webhook | Màn hình thanh toán |
| --- | --- | --- | --- |
| TEST | `GYM_TEST_DB_URL` | `GYM_SEPAY_TEST_WEBHOOK_SECRET` | Mô phỏng trong SePay Test, không có QR ngân hàng |
| LIVE | `DB_URL` | `GYM_SEPAY_LIVE_WEBHOOK_SECRET` | VietQR chuyển tiền thật |

1. Trong [SePay Test](https://developer.sepay.vn/vi/sepay-webhooks/test-mode/bat-dau-nhanh), tạo hoặc sao chép tài khoản MB Bank nhận tiền. Đặt `GYM_SEPAY_BANK=MBBank` và `GYM_SEPAY_ACCOUNT` bằng số tài khoản chính. Điền `GYM_SEPAY_VA` chỉ khi dùng tài khoản ảo.
2. Trong **Cấu hình chung → Cấu trúc mã thanh toán**, thêm tiền tố `GYM` với hậu tố tối thiểu và tối đa đều bằng `12`, loại **Số và chữ**. Giữ nguyên cấu hình của các ứng dụng khác.
3. Tạo webhook nhận **Tiền vào**, lọc tài khoản và tiền tố `GYM`, định dạng **JSON**, xác thực **HMAC-SHA256**. Dùng URL `https://<ten-mien-ngrok>/api/sepay/webhook`. Lưu khóa Test vào `GYM_SEPAY_TEST_WEBHOOK_SECRET` trong `backend/.env`. Không đưa khóa vào Git hoặc Angular.
4. Với máy local, điền `GYM_SEPAY_NGROK_DOMAIN` (chỉ tên miền) và `GYM_SEPAY_NGROK_AUTHTOKEN`. Nếu dùng chung tên miền với HomeCare, dừng backend HomeCare trước. Nếu có HTTPS công khai riêng, dùng URL tương ứng và để trống tên miền ngrok.
5. Đặt `GYM_SEPAY_MODE=TEST` và `GYM_SEPAY_ENABLED=true`, chạy backend và frontend như trên. Nếu dùng ngrok, kiểm tra log `SePay TEST · Webhook đã kết nối`. Backend tự mở đường hầm chỉ cho POST đến URL webhook.
6. Đăng nhập hội viên, vào **Gói tập và thanh toán**, chọn gói. Trong [Mô phỏng giao dịch](https://developer.sepay.vn/vi/tien-ich-khac/test-mode/mo-phong-giao-dich), chọn **Tiền vào**, nhập đúng số tiền và nội dung `GYM…` của đơn. Gửi thử một lần. Kiểm tra giao dịch thành công và thời hạn gói sau khi backend xác thực webhook.
7. Với LIVE, cấu hình lại tài khoản, mẫu mã và webhook ở môi trường Live của SePay. Điền khóa Live riêng, kiểm tra `DB_URL` và tài khoản thật rồi đặt `GYM_SEPAY_MODE=LIVE`. Nếu hai môi trường cùng số tài khoản thì các thiết lập ngân hàng giữ nguyên.

Luồng webhook không cần API Token. Để dùng đối soát bổ sung của Gym, đặt `GYM_SEPAY_RECONCILIATION_ENABLED=true` và điền `GYM_SEPAY_TEST_API_TOKEN` hoặc `GYM_SEPAY_LIVE_API_TOKEN` đúng chế độ. Chỉ điền `GYM_SEPAY_BANK_ACCOUNT_ID` nếu cần lọc theo ID của tài khoản trong môi trường đó. Khi đối soát tắt, nếu webhook bị bỏ lỡ hãy kiểm tra lịch sử gửi trên SePay và gửi lại giao dịch gốc.

## Kiểm thử

JUnit dùng database riêng `gym_management_test`, tắt khởi tạo dữ liệu mẫu và đối soát tự động. Tạo database và cấp quyền Flyway, đọc và ghi trước khi chạy. Bộ mặc định loại trừ nhóm `live-qr`.

```powershell
Set-Location .\backend
.\mvnw.cmd test "-Dspring.profiles.active=live"
```

```powershell
Set-Location .\frontend
npm.cmd test -- --watch=false --build-target=frontend:build:development
npm.cmd run build
```

[Kiểm thử Selenium](e2e/selenium/README.md) yêu cầu cơ sở dữ liệu và tài khoản kiểm thử riêng.

```powershell
.\e2e\selenium\run.ps1 -Plan Smoke -Headless
```
