# Gym Management System (GymPro)

Hệ thống quản lý vận hành phòng tập và cổng đặt lịch hội viên (**Single-Club Gym Management & Booking Platform**), bao gồm **Spring Boot 4.1.2 REST API**, **Angular 21 Frontend (GymPro UI)** và cơ sở dữ liệu **Microsoft SQL Server** quản lý schema bằng **Flyway**.

---

## 1. Kiến trúc tổng quan & Cấu trúc thư mục

```text
Gym-Management/
├── backend/       # Java 25, Spring Boot 4.1.2, Spring Security, JWT, JPA/Hibernate, Flyway V1–V6
├── frontend/      # Angular 21.1 Standalone, Signals, SSR, GymPro Design System
├── database/      # Script SQL Server tổng hợp & từ điển dữ liệu
└── docs/          # Tài liệu yêu cầu, Use Case, ERD, Class/Sequence/Activity Diagram, Postman, Test Cases
```

### Công nghệ sử dụng
- **Backend:** Java 25, Spring Boot `4.1.2`, Spring WebMVC, Spring Data JPA / Hibernate, Spring Security 6, JWT (`jjwt 0.13.0`), Jakarta Validation, Flyway (`flyway-sqlserver`), ZXing (`3.5.4`), SpringDoc OpenAPI (`3.2.0`).
- **Frontend:** Angular `21.1`, TypeScript `5.9`, SCSS (GymPro Light Enterprise & Member Portal UI), `@angular/ssr`, Vitest `4.1`.
- **Database:** Microsoft SQL Server (`localhost:1433`, database `gym_management`).
- **Tích hợp dịch vụ:**
  - **VietQR & SePay Webhook:** Tạo mã QR chuyển khoản tự động và kích hoạt gói tập qua webhook (`Authorization: Apikey <SEPAY_WEBHOOK_API_KEY>`).
  - **ZXing QR Check-in:** Sinh mã QR định danh hội viên (PNG Base64), hỗ trợ xoay mã bảo mật (`rotate`) và quét kiểm tra gói tập tại quầy.
  - **Google Gemini AI Coach:** Trợ lý tư vấn lịch tập & dinh dưỡng cá nhân hóa, lưu lịch sử hội thoại theo từng tài khoản.

---

## 2. Cấu hình Cổng dịch vụ (Port Configuration)

| Thành phần | Địa chỉ / Cổng | Ghi chú |
|---|---|---|
| **SQL Server** | `localhost:1433` | Database: `gym_management` |
| **Backend Spring Boot** | `http://localhost:8081/api` | Dùng cổng `8081` (cổng `8080` dành cho dịch vụ hệ thống `PEMHTTPD-x64`) |
| **Swagger UI** | `http://localhost:8081/api/swagger-ui.html` | Tài liệu OpenAPI trực quan (môi trường `dev`) |
| **OpenAPI JSON** | `http://localhost:8081/api/v3/api-docs` | Đặc tả OpenAPI 3 |
| **Frontend Angular** | `http://localhost:4200` | Kết nối tới `http://localhost:8081/api` (CORS đã cấu hình) |

---

## 3. Các Module Nghiệp vụ (14 Modules)

1. **Xác thực & Phiên (`Auth` — `/api/auth/*`):** Đăng nhập, đăng ký hội viên, làm mới Access Token bằng Refresh Token, đăng xuất thu hồi token, lấy thông tin `/me`, đổi mật khẩu.
2. **Tài khoản (`Users` — `/api/users/*`):** Quản lý tài khoản hệ thống, khóa/mở khóa (`ACTIVE`/`LOCKED`), phân quyền (`ADMIN`, `EMPLOYEE`, `MEMBER`).
3. **Nhân viên (`Employees` — `/api/employees/*`):** Quản lý hồ sơ nhân sự, ca trực (`MORNING`, `AFTERNOON`, `EVENING`, `FULL_TIME`), mức lương, trạng thái làm việc (`ACTIVE`, `ON_LEAVE`, `TERMINATED`).
4. **Hội viên (`Members` — `/api/members/*`):** Quản lý hồ sơ hội viên, thông tin liên hệ khẩn cấp, chỉ số cơ thể (`heightCm`, `weightKg`), hồ sơ cá nhân `/members/me`.
5. **Gói tập (`Packages` — `/api/packages/*`):** Thiết lập gói tập theo hạng (`BASIC`, `SILVER`, `GOLD`, `DIAMOND`, `PT_ONLY`), thời hạn ngày/tháng, số buổi PT, quyền lợi Sauna/khách mời, xóa mềm.
6. **Đăng ký gói tập (`Memberships` — `/api/memberships/*`):** Đăng ký gói tập (`PENDING`), kích hoạt khi thanh toán (`ACTIVE`), gia hạn kế thừa ngày hết hạn (`renew`), hủy gói (`CANCELLED`), tự động cập nhật hết hạn (`EXPIRED`).
7. **Phòng tập (`Rooms` — `/api/rooms/*`):** Quản lý phòng tập (`GYM_FLOOR`, `YOGA`, `BOXING`, `CYCLING`, `SAUNA`, `PT_VIP`), sức chứa, thiết bị nổi bật và trạng thái bảo trì.
8. **Huấn luyện viên (`Trainers` — `/api/trainers/*`):** Hồ sơ PT & HLV lớp Group-X, chuyên môn, chứng chỉ, phí PT theo giờ và lịch giảng dạy (`/trainers/{id}/schedules`).
9. **Lịch tập (`Schedules` — `/api/schedules/*`):** Xếp lịch lớp học, kiểm tra chống trùng lịch phòng tập và chống trùng giờ dạy của HLV.
10. **Đặt lịch (`Bookings` — `/api/bookings/*`):** Hội viên giữ chỗ lớp học (kiểm tra gói tập còn hiệu lực, kiểm tra sức chứa, chống đặt trùng), hủy lịch trước tối thiểu 2 giờ, nhân viên điểm danh (`COMPLETED` / `NO_SHOW`).
11. **Thanh toán (`Payments` — `/api/payments/*` & `/api/payments/webhook/sepay`):** Thanh toán trực tiếp tại quầy (`CASH`, `BANK_TRANSFER`), tạo mã VietQR tự động, xử lý SePay Webhook idempotent, hủy giao dịch chờ và hoàn tiền (`REFUNDED`).
12. **QR Check-in (`Check-In` — `/api/checkin/*`):** Sinh ảnh QR PNG Base64 cho hội viên, làm mới token QR, quét kiểm tra hiệu lực gói tập tại quầy, ghi nhận giờ vào/ra (`CHECKED_IN` / `CHECKED_OUT` / `DENIED`).
13. **AI Coach (`AI Coach` — `/api/ai-coach/*`):** Trò chuyện với trợ lý thể hình tích hợp Google Gemini, lưu và xóa lịch sử hội thoại theo người dùng.
14. **Báo cáo & Thống kê (`Statistics` — `/api/statistics/*`):** Dashboard theo vai trò (`ADMIN`, `EMPLOYEE`, `MEMBER`), biểu đồ doanh thu theo tháng, thống kê cơ cấu hội viên và lượt check-in theo ngày.

---

## 4. Hướng dẫn cài đặt và khởi chạy

### Bước 1: Chuẩn bị SQL Server & File môi trường Backend
1. Đảm bảo SQL Server đang chạy tại `localhost:1433` và đã tạo database `gym_management`.
2. Sao chép [backend/.env.example](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/.env.example) thành `backend/.env` và cấu hình các biến môi trường:
   - `DB_URL=jdbc:sqlserver://localhost:1433;databaseName=gym_management;encrypt=true;trustServerCertificate=true`
   - `DB_USERNAME`, `DB_PASSWORD`
   - `JWT_SECRET` (chuỗi Base64 tối thiểu 64 bytes / 512-bit)
   - `CORS_ALLOWED_ORIGINS=http://localhost:4200`
   - `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_FULL_NAME` (tài khoản Admin khởi tạo tự động nếu DB chưa có Admin)
   - `VIETQR_BANK_BIN`, `VIETQR_ACCOUNT_NO`, `VIETQR_ACCOUNT_NAME`, `SEPAY_WEBHOOK_API_KEY`
   - `GEMINI_API_KEY`, `GEMINI_API_MODEL`

> **Lưu ý bảo mật:** File `backend/.env` đã nằm trong `.gitignore`, tuyệt đối không commit secret lên Git.

### Tài khoản đăng nhập hệ thống
- **Tài khoản `ADMIN` mặc định:** Được khởi tạo tự động lần đầu bởi [DataInitializer.java](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/src/main/java/com/gymmanagement/config/DataInitializer.java) từ 2 biến trong file [backend/.env](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/.env#L7-L8):
  - **Email (`ADMIN_EMAIL`):** `admin@apex.gym`
  - **Mật khẩu (`ADMIN_PASSWORD`):** xem trực tiếp tại dòng 8 của file `backend/.env` (mật khẩu lưu trong bảng `users` được mã hóa `BCrypt`).
  - Sau khi đăng nhập, Admin có thể đổi mật khẩu tại mục **Tài khoản & Bảo mật → Hồ sơ & Đổi mật khẩu** (`/admin/accounts`).
- **Tài khoản `EMPLOYEE` (Nhân viên):** Do `ADMIN` tạo tại trang **Nhân viên** (`/admin/staff`) hoặc **Tài khoản & Bảo mật** (`/admin/accounts`).
- **Tài khoản `MEMBER` (Hội viên):** Tự đăng ký tại trang **Đăng ký hội viên** (`/register`) hoặc do `ADMIN` / `EMPLOYEE` tạo tại trang **Hội viên** (`/admin/members`).

### Bước 2: Chạy Backend Spring Boot (Cổng `8081`)
```powershell
cd backend
# Chạy 134 unit & integration tests
.\mvnw.cmd test

# Đóng gói file JAR
.\mvnw.cmd clean package

# Khởi động máy chủ Backend tại http://localhost:8081/api
.\mvnw.cmd spring-boot:run
```
Khi khởi động, Flyway sẽ tự động kiểm tra và áp dụng 6 migrations (`V1` → `V6`) từ `backend/src/main/resources/db/migration`.

### Bước 3: Chạy Frontend Angular (Cổng `4200`)
Xem hướng dẫn chi tiết của Frontend tại [frontend/README.md](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/frontend/README.md).

```powershell
cd frontend
npm install

# Chạy dev server tại http://localhost:4200
npm start

# Build production & SSR bundles
npm run build

# Chạy unit tests với Vitest
npm test -- --watch=false
```

---

## 5. Tài liệu dự án
- [Tài liệu Frontend Angular 21 (GymPro UI)](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/frontend/README.md)
- [Từ điển Database & Flyway Migrations (V1–V6)](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/database/README.md)
- [Đặc tả yêu cầu chức năng & phi chức năng](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/requirements/functional-requirements.md)
- [Sơ đồ ERD](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/erd/erd.md) & [Class Diagram](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/class-diagram/backend-class-diagram.md)
- [Use Case Diagram](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/use-case/use-case-diagram.md), [Sequence Diagrams](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/sequence-diagram/key-flows.md), [Activity Diagrams](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/activity-diagram/activity-diagrams.md), [System Architecture](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/component-diagram/system-architecture.md)
- [Postman Collection & Tài liệu API](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/api-documentation/README.md)
- [Danh mục Test Cases](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/docs/test-cases/test-cases.md)
