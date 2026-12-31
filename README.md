# GymPro – Quản lý phòng tập

GymPro quản lý hoạt động của một phòng tập, từ đăng ký gói, thanh toán và đặt lịch đến check-in bằng mã QR, xác nhận buổi tập với huấn luyện viên cá nhân (PT) và báo cáo doanh thu.

[Khởi chạy](#bat-dau) · [Tài khoản và phân quyền](#tai-khoan) · [Gói tập và đặt lịch](#goi-tap) · [Thanh toán SePay](#sepay) · [Kiểm thử](#tests)

<a name="bat-dau"></a>

## Khởi chạy

Cần JDK 25 (đặt `JAVA_HOME` trỏ tới JDK này), Node.js 24, npm 11 và SQL Server. Dự án dùng [Spring Boot 4.1.2](backend/pom.xml), [Angular 21](frontend/package.json) và Maven Wrapper. Chạy từng khối lệnh PowerShell từ thư mục gốc của dự án.

### 1. Chuẩn bị SQL Server và cấu hình

Tạo cơ sở dữ liệu `gym_management_sandbox` trên SQL Server. Cấp cho tài khoản ứng dụng quyền đọc, ghi dữ liệu và chạy [các migration Flyway](backend/src/main/resources/db/migration). Khi triển khai LIVE, tạo riêng `gym_management`.

```powershell
if (-not (Test-Path .\backend\.env)) {
    Copy-Item .\backend\.env.example .\backend\.env
}
```

Điền các giá trị sau trong `backend/.env` theo [tệp mẫu](backend/.env.example). Giữ mật khẩu, khóa và token ngoài Git và mã nguồn Angular.

| Biến | Cấu hình khi chạy lần đầu |
| --- | --- |
| `GYM_TEST_DB_URL`, `DB_URL` | URL JDBC lần lượt cho TEST và LIVE. Khai báo `databaseName` khác nhau trong hai URL, kể cả khi chỉ chạy TEST. |
| `DB_USERNAME`, `DB_PASSWORD` | Tài khoản SQL Server dùng để kết nối và chạy Flyway. |
| `JWT_SECRET` | Chuỗi Base64 mã hóa ít nhất 64 byte ngẫu nhiên theo hướng dẫn trong tệp mẫu. |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Email và mật khẩu của quản trị viên đầu tiên. Có thể đặt tên hiển thị bằng `ADMIN_FULL_NAME`. |
| `GYM_SEPAY_MODE`, `GYM_SEPAY_ENABLED` | Giữ `TEST` và `false` để chạy thử mà chưa cần tài khoản SePay. Lúc này ứng dụng chưa tạo được mã thanh toán. |

**`GYM_SEPAY_MODE` chọn cơ sở dữ liệu cho toàn bộ backend**, kể cả khi tắt thanh toán. Cấu hình mặc định dùng Spring profile `dev`. Việc chọn profile `live` không tự chuyển SePay sang LIVE.

### 2. Chạy backend

```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

Backend chạy Flyway khi khởi động. Mở [trang trạng thái API](http://localhost:8081/api/health) và kiểm tra `data.status` có giá trị `UP`. Xem tài liệu API tại [Swagger UI](http://localhost:8081/api/swagger-ui.html) hoặc [OpenAPI JSON](http://localhost:8081/api/v3/api-docs). Cả hai đều bị tắt trong profile `prod`.

### 3. Chạy frontend

Mở cửa sổ PowerShell thứ hai. Chỉ chạy `npm.cmd ci` khi cài mới hoặc khi `package-lock.json` thay đổi.

```powershell
Set-Location .\frontend
npm.cmd ci
npm.cmd start
```

Mở [trang chủ](http://localhost:4200/), xem [bảng giá](http://localhost:4200/packages) hoặc [đăng nhập](http://localhost:4200/login). Nếu đổi `SERVER_PORT`, cập nhật địa chỉ API trong [environment.ts](frontend/src/environments/environment.ts). Nếu đổi địa chỉ frontend, cập nhật `CORS_ALLOWED_ORIGINS` ở backend.

<a name="tai-khoan"></a>

## Tài khoản và phân quyền

Khi chưa có tài khoản `ADMIN` và đã cấu hình cả email lẫn mật khẩu, backend tạo quản trị viên đầu tiên. Đổi `ADMIN_PASSWORD` trong `.env` không thay đổi mật khẩu của tài khoản đã có.

| Vai trò | Công việc chính |
| --- | --- |
| `ADMIN` | Quản lý tài khoản, nhân viên, gói tập, phòng, lịch và tiền công PT. Duyệt yêu cầu hủy gói, xử lý bảo lưu và xem báo cáo. |
| `EMPLOYEE` | Quản lý hồ sơ, đăng ký gói cho hội viên, xử lý lịch đặt, theo dõi thanh toán, quét thẻ và xác nhận buổi PT tại quầy. |
| `TRAINER` | Xem lịch dạy, báo kết quả buổi PT và theo dõi tiền công. |
| `MEMBER` | Đăng ký và thanh toán gói, đặt lịch, xuất trình thẻ QR, xem lịch đã đặt và lịch sử ra vào. |

- **Tạo tài khoản** — Quản trị viên vào [Tài khoản & Cài đặt](http://localhost:4200/admin/accounts). Liên kết tài khoản `TRAINER` với hồ sơ huấn luyện viên và đặt đơn giá mỗi buổi trong [PT và tiền công](http://localhost:4200/admin/pt). Hội viên có thể [tự đăng ký](http://localhost:4200/register).
- **Đổi mật khẩu** — Quản trị viên và nhân viên dùng mục **Hồ sơ & Đổi mật khẩu**. PT và hội viên dùng hồ sơ cá nhân. Quản trị viên có thể chọn **Đặt mật khẩu** cho nhân viên, PT hoặc hội viên đang hoạt động.
- **Quên mật khẩu** — Sau khi xác minh tại quầy, quản trị viên chọn **Cấp mã đặt lại** cho tài khoản khác đang hoạt động. Người dùng chọn **Quên mật khẩu?** trên trang đăng nhập rồi nhập email, mã dùng một lần và mật khẩu mới trong vòng 10 phút.
- **AI Coach** — Người dùng đã đăng nhập có thể [đặt câu hỏi và xem lịch sử trò chuyện](http://localhost:4200/ai-coach). Khi chưa cấu hình Gemini, hệ thống vẫn có thể trả lời từ dữ liệu người dùng và tài liệu nội bộ. Để dùng Gemini, đặt `GEMINI_API_KEY` và chọn mô hình qua `GEMINI_API_MODEL` trong `backend/.env`.

<a name="goi-tap"></a>

## Gói tập và đặt lịch

| Hạng đang bán | Tự tập | Lớp nhóm | Buổi PT |
| --- | --- | --- | --- |
| `SELF` | Có | Không | Không |
| `STANDARD` | Có | Có | Không |
| `PREMIUM` | Có | Có | Theo số buổi của gói |
| `PT_ONLY` | Không | Không | Theo số buổi đã mua |

Phòng tập mở cửa từ **06:00 đến 22:00**. Chỉ hội viên đứng tên được sử dụng gói. Hệ thống giữ lịch sử các hợp đồng `BASIC`, `SILVER`, `GOLD` và `DIAMOND` cũ.

### Đăng ký, bảo lưu và hủy gói

- **Đăng ký** — Chọn gói tại bảng giá hoặc [Gói tập & Thanh toán](http://localhost:4200/portal/payment). Mỗi hội viên chỉ dùng một gói tại một thời điểm. Để đăng ký lại, gói cũ phải hết hạn hoặc đã hủy và hội viên không còn đơn đang chờ.
- **Xác nhận đơn** — Hội viên tự đăng ký có 24 giờ để thanh toán. Nếu nhân viên đăng ký hộ, hội viên có 24 giờ để kiểm tra giá và xác nhận đơn. Sau khi xác nhận, hội viên có 24 giờ để thanh toán.
- **Bảo lưu** — Gói đang sử dụng có thời hạn từ 90 ngày được bảo lưu một lần, từ 1 đến 30 ngày. Quản trị viên kiểm tra lượt vào và lịch tập trước khi duyệt. Hạn gói kéo dài đúng số ngày bảo lưu.
- **Hủy gói** — Hội viên gửi yêu cầu hủy gói đang sử dụng trong **Gói tập & Thanh toán**. Chỉ quản trị viên được duyệt hoặc từ chối. Hủy tự nguyện không được hoàn phí. Hệ thống không tạo phiếu hoàn, hoàn giả lập hoặc ghi giảm mới. Báo cáo thực thu vẫn trừ các khoản đã hoàn thực tế và ghi giảm trong lịch sử.

### Đặt lịch, check-in và xác nhận buổi PT

- **Đặt lịch** — [Chọn lớp hoặc buổi PT](http://localhost:4200/portal/booking) phù hợp với gói và phòng tập. Khi lớp có chỗ trống, người trong danh sách chờ nhận thông báo và tự đặt chỗ. Hệ thống nhắc lịch trong 60 phút trước giờ tập.
- **Điều kiện đặt PT** — Gói phải còn hạn và còn lượt đã xác minh. PT cần phù hợp với gói, có tài khoản hoạt động và đã thiết lập đơn giá.
- **Hủy lịch** — Hội viên hủy miễn phí khi còn hơn 2 giờ trước buổi tập. Trong 2 giờ cuối, hội viên không thể tự hủy lớp nhóm. Hủy PT sát giờ hoặc vắng không lý do sẽ mất một buổi. Nếu PT vắng, quản trị viên trả buổi cho hội viên và không tính công PT.
- **Ra vào phòng tập** — Hội viên mở [Thẻ QR của tôi](http://localhost:4200/portal/my-qr) để nhân viên quét tại quầy. Nhân viên check-out khi hội viên ra về. Với `PT_ONLY`, hội viên chỉ được vào trong giờ mở cửa, từ 30 phút trước giờ hẹn đến trước khi buổi PT kết thúc.
- **Xác nhận buổi PT** — Sau khi buổi tập kết thúc và hội viên đã check-in, PT báo đã dạy. Nếu PT báo muộn, nhân viên vẫn có thể check-out trước. Khi hội viên đã check-out và PT đã báo, nhân viên xác nhận buổi tại [QR Check-in](http://localhost:4200/admin/qr-checkin). Hệ thống chỉ tính công cho buổi đã xác nhận, theo đơn giá lúc đặt. Việc trả lương diễn ra ngoài hệ thống.

<a name="sepay"></a>

## Thanh toán SePay

| Chế độ | URL SQL Server | Khóa webhook | Cách thanh toán |
| --- | --- | --- | --- |
| `TEST` | `GYM_TEST_DB_URL` | `GYM_SEPAY_TEST_WEBHOOK_SECRET` | Mô phỏng giao dịch trong SePay Test, không tạo QR ngân hàng |
| `LIVE` | `DB_URL` | `GYM_SEPAY_LIVE_WEBHOOK_SECRET` | Chuyển tiền thật bằng VietQR |

### Mô phỏng một giao dịch trong TEST

1. Trong [SePay Test](https://developer.sepay.vn/vi/sepay-webhooks/test-mode/bat-dau-nhanh), tạo hoặc sao chép tài khoản MB Bank nhận tiền. Đặt `GYM_SEPAY_BANK=MBBank` và điền số tài khoản chính vào `GYM_SEPAY_ACCOUNT`. Chỉ điền `GYM_SEPAY_VA` khi dùng tài khoản ảo.
2. Trong [Cấu hình chung → Cấu trúc mã thanh toán](https://developer.sepay.vn/vi/sepay-webhooks/cau-hinh-ma-thanh-toan), thêm tiền tố `GYM`, chọn **Số và chữ** và đặt độ dài tối thiểu lẫn tối đa của hậu tố là `12`. Giữ nguyên cấu hình của các ứng dụng khác.
3. Tạo webhook nhận **Tiền vào**, lọc theo tài khoản và tiền tố `GYM`, chọn định dạng **JSON** và [xác thực HMAC-SHA256](https://developer.sepay.vn/vi/sepay-webhooks/xac-thuc). Đặt URL `https://<ten-mien-cong-khai>/api/sepay/webhook`. Lưu khóa Test vào `GYM_SEPAY_TEST_WEBHOOK_SECRET`.
4. Nếu chạy qua ngrok, điền `GYM_SEPAY_NGROK_DOMAIN` (chỉ tên miền) và `GYM_SEPAY_NGROK_AUTHTOKEN`. Đảm bảo tên miền chưa được tiến trình khác sử dụng. Backend tự mở đường hầm chỉ cho `POST /api/sepay/webhook`. Nếu đã có HTTPS công khai, để trống tên miền ngrok.
5. Đặt `GYM_SEPAY_MODE=TEST` và `GYM_SEPAY_ENABLED=true`, sau đó khởi động lại backend. Nếu dùng ngrok, kiểm tra log `SePay TEST · Webhook đã kết nối`.
6. Đăng nhập bằng tài khoản hội viên, chọn gói và tạo mã thanh toán. Mã có hiệu lực tối đa **15 phút** và hết hiệu lực sớm hơn nếu đơn hết hạn. Trong [Mô phỏng giao dịch](https://developer.sepay.vn/vi/tien-ich-khac/test-mode/mo-phong-giao-dich), chọn **Tiền vào**, nhập đúng số tiền và toàn bộ mã `GYM…` của đơn vào nội dung chuyển khoản.
7. Gửi giao dịch một lần rồi kiểm tra trạng thái thanh toán và thời hạn gói trong **Gói tập & Thanh toán**. Backend xác thực webhook, kiểm tra tài khoản nhận, mã và số tiền trước khi kích hoạt gói. Gửi lại cùng giao dịch không kích hoạt gói lần thứ hai.

### Đối soát và chuyển sang LIVE

Webhook không cần API token. Nếu backend không nhận được webhook và đối soát đang tắt, hãy kiểm tra lịch sử gửi trên SePay rồi gửi lại giao dịch gốc.

Để quản trị viên đối soát trong **Thanh toán**, đặt `GYM_SEPAY_RECONCILIATION_ENABLED=true` và điền `GYM_SEPAY_TEST_API_TOKEN` hoặc `GYM_SEPAY_LIVE_API_TOKEN` đúng chế độ. Chỉ điền `GYM_SEPAY_BANK_ACCOUNT_ID` khi cần lọc theo ID tài khoản.

**LIVE sử dụng tiền thật.** Kiểm tra `DB_URL`, tài khoản nhận tiền, cấu trúc mã thanh toán và webhook trên SePay Live. Dùng khóa HMAC riêng cho LIVE. Đặt `GYM_SEPAY_MODE=LIVE` và `GYM_SEPAY_ENABLED=true`, khởi động lại backend rồi đăng nhập lại vào đúng môi trường.

<a name="tests"></a>

## Kiểm thử

### Backend

Tạo riêng `gym_management_test` và cấp quyền chạy Flyway, đọc và ghi dữ liệu. [Cấu hình JUnit](backend/src/test/resources/config/application.properties) dùng `localhost:1433` và thông tin đăng nhập SQL Server của ứng dụng theo mặc định. Có thể đặt riêng `TEST_DB_SERVER`, `TEST_DB_USERNAME` và `TEST_DB_PASSWORD`. Bộ kiểm thử mặc định loại trừ nhóm `live-qr` và tắt đối soát tự động.

```powershell
Set-Location .\backend
.\mvnw.cmd test -Punit
.\mvnw.cmd test -Pintegration "-Dspring.profiles.active=live"
```

Chạy cả hai nhóm một lượt bằng `.\mvnw.cmd test "-Dspring.profiles.active=live"`. Profile Spring nạp cấu hình ứng dụng. JUnit dùng URL riêng của `gym_management_test`, khóa giả và bộ giả lập thanh toán. Một số ca kiểm tra định dạng QR của chế độ LIVE hoàn toàn cục bộ.

### Frontend

Sau khi cài các gói npm, chạy kiểm thử một lần rồi kiểm tra bản dựng production.

```powershell
Set-Location .\frontend
npm.cmd test -- --watch=false --build-target=frontend:build:development
npm.cmd run build
```

### Selenium

Từ thư mục gốc, dùng Windows PowerShell 5.1 hoặc PowerShell 7 trên Windows. Lệnh đầu chỉ liệt kê các ca. Lệnh thứ hai tự tạo bản sao giới hạn cho kiểm thử, chạy 6 ca rồi dọn DB tạm. Chỉ đọc lịch sử Flyway và 5 gói từ `gym_management`. Xem [điều kiện chạy](e2e/selenium/README.md) và [kế hoạch Chương 4](e2e/selenium/TEST-PLAN.md).

```powershell
.\e2e\selenium\run.ps1 -Plan Smoke -Preview
.\e2e\selenium\run.ps1 -Plan Smoke -Headless
```
