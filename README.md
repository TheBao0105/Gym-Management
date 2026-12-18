# GymPro – Hệ thống quản lý phòng tập

GymPro hỗ trợ vận hành **một cơ sở phòng tập**. Nhân viên quản lý hội viên, gói tập, lịch lớp và lượt ra vào. Hội viên có thể đăng ký gói, thanh toán qua QR MB Bank, đặt lớp và xem lịch sử tập luyện.

[Chạy trên máy cá nhân](#khoi-chay) · [Kiểm thử](#kiem-thu) · [Việc cần hoàn thiện](#hoan-thien) · [Kịch bản bảo vệ](#bao-ve)

## Kiến trúc và phạm vi

| Thành phần | Công nghệ và mã nguồn |
| --- | --- |
| Giao diện | [Angular 21, TypeScript, SCSS, Vitest](frontend/package.json). Angular dựng sẵn trang đăng nhập và đăng ký, các trang còn lại chạy trên trình duyệt theo [cấu hình render](frontend/src/app/app.routes.server.ts). |
| REST API | [Java 25, Spring Boot 4.1.2](backend/pom.xml), Spring Security, JWT, Spring Data JPA, Jakarta Validation, JUnit và Mockito. |
| Cơ sở dữ liệu | Microsoft SQL Server. [Flyway V1–V7](backend/src/main/resources/db/migration) quản lý lược đồ. Hibernate kiểm tra tính tương thích khi khởi động. |
| Tích hợp | ZXing và jsQR cho thẻ hội viên, QR MB Bank và SePay cho thanh toán, Google Gemini cho AI Coach. |

### Vai trò đăng nhập

| Vai trò | Chức năng tiêu biểu |
| --- | --- |
| `ADMIN` | Quản lý tài khoản, nhân viên, vận hành phòng tập, xem báo cáo doanh thu và xử lý hoàn tiền. |
| `EMPLOYEE` | Quản lý hội viên, gói tập, lịch lớp, đặt chỗ, theo dõi thanh toán và quét QR tại quầy. |
| `MEMBER` | Quản lý hồ sơ cá nhân, đăng ký gói, thanh toán, đặt và hủy lớp, xem thẻ QR và lịch sử của mình. |

Huấn luyện viên có hồ sơ và lịch dạy riêng. [Role.java](backend/src/main/java/com/gymmanagement/enums/Role.java) hiện định nghĩa ba vai trò ở trên. Khi xây dựng sơ đồ phân quyền, đối chiếu [định tuyến Angular](frontend/src/app/app.routes.ts) với quyền truy cập tại [các controller](backend/src/main/java/com/gymmanagement/controller).

### Các nhóm nghiệp vụ

Các đường dẫn dưới đây dùng chung tiền tố `/api`.

| Nhóm | Đường dẫn | Hành vi chính |
| --- | --- | --- |
| Xác thực và tài khoản | `/auth`, `/users` | Đăng ký hội viên, đăng nhập, làm mới phiên, đổi mật khẩu, khóa tài khoản và phân quyền. |
| Hồ sơ | `/employees`, `/members`, `/trainers` | Quản lý nhân viên, hội viên, chuyên môn và lịch dạy của huấn luyện viên. |
| Gói tập | `/packages`, `/memberships` | Quản lý giá và thời hạn, đăng ký, gia hạn, kích hoạt, hủy và xử lý hết hạn. |
| Lịch lớp | `/rooms`, `/schedules`, `/bookings` | Kiểm tra trùng phòng và huấn luyện viên, sức chứa, điều kiện đặt chỗ và điểm danh. Hội viên chỉ được hủy khi còn hơn 2 giờ trước giờ học. |
| Thanh toán | `/payments`, `/payments/webhook/sepay` | Tạo QR, theo dõi giao dịch, xử lý thông báo lặp, hủy giao dịch chờ và ghi nhận hoàn tiền. |
| Ra vào | `/checkin` | Cấp và đổi QR hội viên, kiểm tra gói tập, ghi nhận giờ vào, giờ ra và lần bị từ chối. |
| Thống kê | `/statistics` | Tổng quan theo vai trò, doanh thu, hội viên và lượt check-in. |
| AI Coach | `/ai-coach` | Tư vấn tập luyện, dinh dưỡng và quản lý lịch sử trò chuyện theo tài khoản. |

### Luồng thanh toán

1. Đăng ký hoặc gia hạn tạo yêu cầu gói tập ở trạng thái `PENDING`.
2. Backend tạo giao dịch `MB_BANK` và mã QR qua `POST /api/payments/create-qr`. [PaymentService](backend/src/main/java/com/gymmanagement/service/PaymentService.java) chặn tạo giao dịch thu trực tiếp mới. `CASH`, `BANK_TRANSFER` và `VIETQR` được giữ để đọc dữ liệu cũ.
3. Backend xác thực thông báo SePay, đối chiếu mã tham chiếu, số tiền và kiểm tra giao dịch trùng. Gói tập chỉ được kích hoạt khi backend xác nhận thanh toán hợp lệ. Việc hiển thị QR hoặc thao tác trên trình duyệt không xác nhận đã thanh toán.

<a id="khoi-chay"></a>
## Chạy trên máy cá nhân

Các lệnh PowerShell bên dưới bắt đầu từ thư mục gốc của dự án. Chuẩn bị JDK 25 với `JAVA_HOME` trỏ tới JDK, Node.js và npm, SQL Server có thể kết nối qua TCP. Môi trường đã dùng để build giao diện là Node.js 24 và npm 11.

### 1. Chuẩn bị SQL Server và cấu hình

Tạo database `gym_management` trên SQL Server và cấp cho tài khoản ứng dụng quyền chạy các migration trong database đó. Kiểm tra kết nối bằng tài khoản dự định dùng. Cấu hình mẫu dùng `localhost:1433`.

```powershell
& "$env:JAVA_HOME\bin\java.exe" -version
node --version
npm.cmd --version
if (-not (Test-Path -LiteralPath .\backend\.env)) {
    Copy-Item -LiteralPath .\backend\.env.example -Destination .\backend\.env
}
```

Điền giá trị trong `backend/.env` theo [mẫu cấu hình](backend/.env.example) và [application.properties](backend/src/main/resources/application.properties). Giữ mật khẩu, khóa API và thông tin tài khoản nhận tiền ngoài Git, ảnh chụp và slide.

| Mục đích | Biến cần kiểm tra |
| --- | --- |
| SQL Server | `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`. Ví dụ URL cho máy phát triển là `jdbc:sqlserver://localhost:1433;databaseName=gym_management;encrypt=true;trustServerCertificate=true`. |
| JWT và CORS | `JWT_SECRET` dùng khóa ngẫu nhiên mã hóa Base64 theo mẫu 64 byte. `CORS_ALLOWED_ORIGINS` mặc định là `http://localhost:4200`. |
| Quản trị viên ban đầu | `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_FULL_NAME`. [DataInitializer](backend/src/main/java/com/gymmanagement/config/DataInitializer.java) chỉ tạo tài khoản khi chưa có ADMIN và đã cung cấp email, mật khẩu. Sửa các biến này không đổi mật khẩu tài khoản đã tồn tại. |
| QR MB Bank | `MB_BANK_CODE`, `MB_ACCOUNT_NUMBER`, `MB_ACCOUNT_NAME`, `PAYMENT_QR_EXPIRES_MINUTES`. |
| Webhook SePay | Cấu hình khớp với phương thức đang dùng. [PaymentWebhookService](backend/src/main/java/com/gymmanagement/service/PaymentWebhookService.java) hỗ trợ chữ ký HMAC với `SEPAY_WEBHOOK_SECRET` hoặc xác thực API key với `SEPAY_WEBHOOK_API_KEY`. |
| Đối soát định kỳ | `SEPAY_RECONCILIATION_ENABLED` mặc định là `false`. Khi bật, kiểm tra `SEPAY_API_TOKEN` và `SEPAY_BANK_ACCOUNT_ID`. |
| AI Coach | `GEMINI_API_KEY`, `GEMINI_API_MODEL`. Kiểm tra kết nối dịch vụ trước khi trình diễn. |

### 2. Khởi động backend

```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

Flyway áp dụng các migration còn thiếu khi khởi động. [V2](backend/src/main/resources/db/migration/V2__seed_data.sql) tạo dữ liệu mẫu cho gói tập, phòng và huấn luyện viên. Cần xếp lịch lớp theo ngày demo. Backend cũng kiểm tra gói và giao dịch quá hạn khi khởi động.

### 3. Khởi động frontend trong cửa sổ PowerShell khác

```powershell
Set-Location .\frontend
# Chỉ cần cài phụ thuộc khi chuẩn bị bản sao mới của dự án
npm.cmd ci
npm.cmd start
```

| Dịch vụ | Địa chỉ mặc định |
| --- | --- |
| Giao diện | [http://localhost:4200](http://localhost:4200) |
| Kiểm tra API | [http://localhost:8081/api/health](http://localhost:8081/api/health) |
| Tài liệu API ở profile `dev` | [Swagger UI](http://localhost:8081/api/swagger-ui.html) · [OpenAPI JSON](http://localhost:8081/api/v3/api-docs) |

Nếu đổi cổng API, cập nhật `SERVER_PORT` và [địa chỉ API của Angular](frontend/src/environments/environment.ts). Nếu đổi địa chỉ giao diện, cập nhật `CORS_ALLOWED_ORIGINS`. Để nhận webhook thực tế, SePay cần truy cập được địa chỉ công khai trỏ đến `POST /api/payments/webhook/sepay`. Địa chỉ `localhost` chỉ dùng được trên máy đang chạy ứng dụng.

<a id="kiem-thu"></a>
## Kiểm thử và đóng gói

Chạy từng khối lệnh từ thư mục gốc. Dùng Maven Wrapper đi kèm dự án. Các lệnh dưới đây giữ nguyên cấu hình loại trừ nhóm `live-qr` trong [pom.xml](backend/pom.xml).

**Unit test backend cho các luồng chính**

```powershell
Set-Location .\backend
.\mvnw.cmd "-Dtest=AuthServiceTest,MembershipServiceTest,BookingServiceTest,PaymentServiceTest,PaymentWebhookServiceTest,CheckInServiceTest" test
```

**Kiểm thử tích hợp và đóng gói backend**

[Cấu hình kiểm thử](backend/src/test/resources/config/application.properties) trỏ tới **gym_management_test** và tắt đối soát SePay. Tạo database này trên SQL Server, cấp quyền chạy Flyway, đọc và ghi dữ liệu cho tài khoản kiểm thử rồi kiểm tra kết nối. Mặc định dùng `localhost:1433` và tài khoản SQL từ `backend/.env`. Để dùng máy chủ hoặc tài khoản riêng, đặt `TEST_DB_SERVER`, `TEST_DB_USERNAME` và `TEST_DB_PASSWORD`. Lệnh `package` cũng chạy các test mặc định.

```powershell
Set-Location .\backend
.\mvnw.cmd "-Dtest=SecurityMatrixIntegrationTest,StatisticsIntegrationTest,CheckInIntegrationTest" test
.\mvnw.cmd package
```

**Kiểm thử và build production cho Angular**

```powershell
Set-Location .\frontend
npm.cmd test -- --watch=false
npm.cmd run build
```

Xem kết quả JUnit trong `backend/target/surefire-reports` và bản build Angular trong `frontend/dist/frontend`. Khi lập báo cáo kiểm thử, ghi rõ phiên bản mã nguồn, môi trường, phạm vi đã chạy, số ca đạt, lỗi, bỏ qua và chưa chạy.

**Kiểm thử giao diện bằng Selenium và TestNG**

Từ thư mục gốc, chọn một lệnh theo [kế hoạch AT](e2e/selenium/TEST-PLAN.md).

| Mục đích | Lệnh |
|---|---|
| Kiểm tra nhanh 6 ca | `.\e2e\selenium\run.ps1 -Plan Smoke` |
| Trình diễn 8 ca theo luồng hội viên → nhân viên → quản trị viên | `.\e2e\selenium\run.ps1 -Plan Demo` |
| Chạy 93 ca hồi quy | `.\e2e\selenium\run.ps1 -Plan Regression -Headless` |

Demo và Regression ghi dữ liệu vào `gym_management_demo`. Thêm `-Preview` để xem danh sách trước khi chạy. Xem [hướng dẫn, phạm vi từng ca và cách đọc báo cáo](e2e/selenium/README.md).

Mỗi lần chạy lưu báo cáo TestNG tại `e2e/selenium/target/run-*/testng/index.html`. Tệp `Report.md` trong cùng thư mục lần chạy liên kết đến ảnh Selenium. Kết quả JUnit của backend nằm trong `backend/target/surefire-reports`.

<a id="hoan-thien"></a>
## Tiến độ hoàn thiện trước khi bảo vệ

### P0 – Nghiệp vụ và kiểm thử

- [x] Tách database kiểm thử, dùng định danh riêng cho dữ liệu check-in và chạy lặp lại trên SQL Server.
- [x] Kiểm tra nhãn và đường dẫn điều hướng cho cả VI và EN.
- [x] Giới hạn trang đặt lớp từ thời điểm tìm kiếm đến hết ngày thứ bảy, tính cả hôm nay. Tải đủ các trang trong khoảng này.
- [x] Tổng hợp tăng trưởng gói theo tháng và xếp hạng huấn luyện viên tại SQL Server. [Test thống kê](backend/src/test/java/com/gymmanagement/StatisticsIntegrationTest.java) kiểm tra 101 đăng ký và 31 lớp hợp lệ bên cạnh bản ghi bị hủy.
- [x] Kiểm tra thông báo thanh toán có chữ ký bằng dữ liệu thử nghiệm, sai số tiền, sai tham chiếu, gửi lặp và xử lý đồng thời. Xem [test tích hợp thanh toán](backend/src/test/java/com/gymmanagement/PaymentIntegrationTest.java) và [test webhook](backend/src/test/java/com/gymmanagement/service/PaymentWebhookServiceTest.java).
- [x] Đọc lại ảnh PNG bằng ZXing, kiểm tra vào, ra, quét trùng và hết hạn. Hồ sơ thông thường không trả mã QR. Nhân viên xem mã hiện tại qua `GET /api/members/{id}/qr`, chỉ cấp lại khi chọn thao tác tương ứng.
- [ ] Kiểm tra camera vật lý tại phòng báo cáo và xác nhận một giao dịch thật qua SePay trong môi trường được phép. Không dùng dữ liệu demo để kết luận giao dịch ngân hàng đã được xác minh.

### P1 – Giao diện và dữ liệu demo

- [x] Hiển thị danh sách hội viên và lịch sử tập dạng thẻ trên điện thoại, giữ đủ nhãn và trạng thái.
- [x] Đưa AI Coach lên thanh trên cùng, gọn sidebar ở màn hình laptop, bỏ tiêu đề Dashboard lặp, gom thao tác hội viên vào menu.
- [x] Chuyển ngôn ngữ trên trang đặt lớp, gồm bộ lọc ngày, chỗ trống, thông báo lỗi và hộp xác nhận.
- [x] Chuẩn bị bộ dữ liệu trình diễn tách biệt với môi trường phát triển.

### Chạy bản demo cục bộ

Dùng SQL Server tại `localhost:1433` với database **gym_management_demo** và cấp quyền giống môi trường phát triển cho tài khoản SQL trong `backend/.env`. Chạy lệnh sau thay cho lệnh khởi động backend thông thường. Chỉ chạy một backend trên cổng 8081.

```powershell
Set-Location .\backend
if (-not (Test-Path -LiteralPath .\.env.demo)) {
    function New-GymDemoKey([int]$size) {
        $bytes = New-Object byte[] $size
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        [Convert]::ToBase64String($bytes)
    }
    @(
        "DEMO_JWT_SECRET=$(New-GymDemoKey 64)"
        "DEMO_ADMIN_PASSWORD=$(New-GymDemoKey 18)"
        "DEMO_EMPLOYEE_PASSWORD=$(New-GymDemoKey 18)"
        "DEMO_MEMBER_PASSWORD=$(New-GymDemoKey 18)"
    ) | Set-Content -LiteralPath .\.env.demo -Encoding ascii
}
.\mvnw.cmd "-Dspring-boot.run.profiles=demo" spring-boot:run
```

Khởi động Angular như hướng dẫn phía trên. Mật khẩu cục bộ nằm trong `backend/.env.demo` và được Git bỏ qua. Giữ lại tệp này giữa các lần chạy vì mật khẩu chỉ được đặt khi tạo tài khoản.

| Tài khoản mẫu | Biến mật khẩu | Dùng để |
| --- | --- | --- |
| `admin@gympro.example` | `DEMO_ADMIN_PASSWORD` | Tổng quan, báo cáo, phân quyền |
| `staff@gympro.example` | `DEMO_EMPLOYEE_PASSWORD` | Quét QR và ghi nhận giờ ra |
| `member01@gympro.example` | `DEMO_MEMBER_PASSWORD` | Gói còn hạn lúc khởi tạo, đặt lớp Yoga và xem lịch sử |
| `member20@gympro.example` | `DEMO_MEMBER_PASSWORD` | Thử từ chối check-in với gói hết hạn |

[Profile demo](backend/src/main/resources/application-demo.properties) chỉ lắng nghe trên máy cục bộ, không dùng khóa Gemini, tài khoản nhận tiền hoặc webhook thật. [Dữ liệu mẫu](backend/src/main/resources/db/demo/seed.sql) gồm 20 hội viên, giao dịch minh họa có nhà cung cấp `DEMO` và lịch sử ra vào. Khi khởi động lại, ứng dụng bổ sung các khung giờ còn trống cho tuần mới và giữ nguyên các lượt đặt đã có. Kiểm tra ngày hết hạn trước buổi bảo vệ.

<a id="bao-ve"></a>
## Kịch bản bảo vệ

Dùng profile demo cho các bước 1 và 3–6. Với bước 2, dùng kết quả test tích hợp hoặc video đã xác minh từ môi trường có kết nối SePay. Kiểm tra camera, mạng và dữ liệu thống kê trước buổi báo cáo.

| Bước | Thao tác | Kết quả cần quan sát |
| --- | --- | --- |
| 1 | ADMIN mở Dashboard và báo cáo | Giải thích được kỳ thống kê và đối chiếu được số liệu với dữ liệu mẫu. |
| 2 | MEMBER đăng ký gói và mở QR thanh toán | Gói chờ thanh toán cho đến khi backend xác nhận giao dịch hợp lệ. |
| 3 | MEMBER đặt lớp còn chỗ, thử đặt lại và chọn lớp đầy | Ghi nhận đúng một lượt đặt hợp lệ, thông báo rõ lý do từ chối. |
| 4 | EMPLOYEE quét thẻ hội viên, quét trùng và thử thẻ hết hạn | Ghi nhận lượt vào hợp lệ, từ chối các tình huống không đủ điều kiện. |
| 5 | EMPLOYEE ghi nhận giờ ra, MEMBER mở lịch sử | Hiển thị đúng lượt tập của hội viên đang đăng nhập và phân biệt với lịch sử đặt lớp. |
| 6 | EMPLOYEE thử mở trang quản lý tài khoản của ADMIN | Hệ thống từ chối truy cập. |

Nếu mạng gián đoạn, dùng video đã ghi từ lần chạy thử cho phần SePay hoặc AI Coach. Chuẩn bị sơ đồ kiến trúc, ERD, Use Case, luồng thanh toán và báo cáo kiểm thử cùng bản mã nguồn nộp. Kiểm tra lại trên một bản sao mới để phát hiện tệp còn thiếu và liên kết chỉ hoạt động trên máy phát triển.
