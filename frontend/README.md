# GymPro Frontend — Hệ thống Quản lý & Đặt lịch Phòng Gym (Angular 21)

Giao diện Web của dự án **Gym Management System (GymPro)** được phát triển bằng **Angular 21.1** (Standalone Components, Signals, `@angular/ssr`), thiết kế theo hệ thống giao diện **GymPro** và kết nối trực tiếp tới **Spring Boot 4.1.2 REST API** tại `http://localhost:8081/api`.

---

## 1. Công nghệ & Kiến trúc Frontend

- **Framework:** Angular `21.1.x` (Standalone Components, Angular Signals, Lazy-loaded Routes)
- **SSR / Prerender:** `@angular/ssr` (`RenderMode.Prerender` cho `/login` và `/register`, `RenderMode.Client` cho các trang yêu cầu xác thực JWT; lưu trữ token an toàn qua `StorageService` có kiểm tra `isPlatformBrowser`)
- **Styling & Design System:** SCSS thuần theo hệ thống thiết kế **GymPro** (`Inter` + `JetBrains Mono`, `.tabular-nums`, sidebar tối `#101827` cho Admin/Nhân viên, sidebar sáng `#ffffff` kèm thanh điều hướng đáy cố định trên mobile cho Hội viên)
- **HTTP & Bảo mật:**
  - `ApiService` & `GymApiService`: đóng gói toàn bộ REST API của 14 module Backend
  - `authInterceptor`: tự động đính kèm `Authorization: Bearer <accessToken>` và tự động gọi `/api/auth/refresh` khi token hết hạn (`401`)
  - `errorInterceptor`: bắt lỗi kết nối (`status 0`), từ chối phân quyền (`403`) và lỗi máy chủ (`>= 500`) hiển thị qua `ToastService`
  - Route Guards: `authGuard`, `roleGuard` (`ADMIN`, `EMPLOYEE`, `MEMBER`), `guestGuard`
- **Unit Testing:** Vitest `4.1` + `@angular/build:unit-test`

---

## 2. Cấu trúc thư mục (`frontend/src/`)

```text
frontend/src/
├── app/
│   ├── core/
│   │   ├── guards/
│   │   │   ├── auth.guard.ts                # Bảo vệ các route yêu cầu đăng nhập
│   │   │   ├── guest.guard.ts               # Chuyển hướng người đã đăng nhập khỏi /login, /register
│   │   │   └── role.guard.ts                # Kiểm tra phân quyền RBAC theo data.roles
│   │   ├── interceptors/
│   │   │   ├── auth.interceptor.ts          # Đính kèm Bearer JWT & tự động Refresh Token
│   │   │   └── error.interceptor.ts         # Thông báo lỗi HTTP toàn cục
│   │   ├── models/
│   │   │   ├── api.models.ts                # Toàn bộ DTO khớp với Spring Boot Backend
│   │   │   └── gym.model.ts                 # Kiểu User & UserRole ('ADMIN' | 'EMPLOYEE' | 'MEMBER')
│   │   └── services/
│   │       ├── ai-chatbot.service.ts        # Kết nối API /api/ai-coach (chat, history, clear)
│   │       ├── api.service.ts               # HTTP client cơ sở đọc environment.apiUrl
│   │       ├── auth.service.ts              # Đăng nhập, đăng ký, làm mới token, đổi mật khẩu
│   │       ├── gym-api.service.ts           # Service nghiệp vụ gọi 14 nhóm REST API Backend
│   │       ├── storage.service.ts           # Wrapper localStorage an toàn với SSR
│   │       └── toast.service.ts             # Quản lý thông báo Toast
│   ├── shared/
│   │   └── components/
│   │       ├── layout/main-layout.component.ts          # Khung ứng dụng + Mobile Bottom Nav cho Hội viên
│   │       ├── sidebar/sidebar.component.ts             # Sidebar tối (Admin/Staff) & sáng (Member)
│   │       ├── header/header.component.ts               # Topbar hiển thị tiêu đề trang & hồ sơ nhanh
│   │       ├── pagination/pagination.component.ts       # Phân trang dùng chung
│   │       ├── confirm-dialog/confirm-dialog.component.ts # Hộp thoại xác nhận xóa/hủy có nhập lý do
│   │       ├── chatbot/chatbot-widget.component.ts      # Widget nổi GymPro AI Coach
│   │       └── toast/toast.component.ts                 # Hiển thị thông báo góc phải trên
│   ├── pages/
│   │   ├── auth/
│   │   │   ├── login.component.ts                       # Đăng nhập (/login)
│   │   │   └── register.component.ts                    # Đăng ký hội viên mới (/register)
│   │   ├── admin/
│   │   │   ├── dashboard/admin-dashboard.component.ts   # Tổng quan theo vai trò ADMIN / EMPLOYEE
│   │   │   ├── qr-checkin/qr-checkin.component.ts       # Quét QR / nhập mã HV, kiểm tra gói, check-out
│   │   │   ├── bookings/booking-management.component.ts # Quản lý đặt lịch lớp, điểm danh, hủy lịch
│   │   │   ├── schedule/schedule-management.component.ts# Quản lý lịch lớp, kiểm tra trùng phòng/HLV
│   │   │   ├── payments/payment-management.component.ts # Thu tiền tại quầy, tạo VietQR, hoàn tiền
│   │   │   ├── members/member-management.component.ts   # Hồ sơ hội viên, gán gói tập, đổi trạng thái
│   │   │   ├── memberships/membership-management.component.ts # Quản lý đăng ký gói, gia hạn, hủy gói
│   │   │   ├── packages/package-management.component.ts # Quản lý gói tập (ADMIN CRUD, EMPLOYEE xem)
│   │   │   ├── trainers/trainer-management.component.ts # Quản lý HLV, chuyên môn & xem lịch dạy
│   │   │   ├── rooms/room-management.component.ts       # Quản lý phòng tập, thiết bị & trạng thái
│   │   │   ├── reports/report-analytics.component.ts    # Báo cáo doanh thu 3/6/12 tháng, HV, check-in
│   │   │   ├── staff/staff-management.component.ts      # Quản lý nhân viên (ADMIN)
│   │   │   └── accounts/account-management.component.ts # Quản lý tài khoản & đổi mật khẩu (ADMIN)
│   │   ├── member/
│   │   │   ├── portal-dashboard/member-portal-dashboard.component.ts # Trang chủ Cổng hội viên
│   │   │   ├── payment/member-payment.component.ts      # Đăng ký/gia hạn gói & thanh toán VietQR
│   │   │   ├── booking/member-booking.component.ts      # Chọn ngày (7 ngày tới) & đặt chỗ lớp Group-X
│   │   │   ├── history/member-history.component.ts      # Lịch tập đã đặt & hủy lịch trước >= 2 giờ
│   │   │   ├── my-qr/member-my-qr.component.ts          # Thẻ QR động (ZXing PNG Base64), xoay mã, tải PNG
│   │   │   └── profile/member-profile.component.ts      # Cập nhật hồ sơ (/members/me) & đổi mật khẩu
│   │   └── ai-coach/
│   │       └── ai-coach-page.component.ts               # Trang trò chuyện GymPro AI Coach toàn màn hình
│   ├── app.config.ts
│   ├── app.routes.ts
│   └── app.routes.server.ts
├── environments/
│   ├── environment.ts                                   # apiUrl: 'http://localhost:8081/api'
│   └── environment.prod.ts                              # apiUrl: '/api'
├── index.html
└── styles.scss                                          # GymPro Design System & utility classes
```

---

## 3. Phân quyền truy cập Route (RBAC)

| Đường dẫn (Route) | Component | Quyền truy cập (`roles`) | Mô tả chức năng |
|---|---|---|---|
| `/login` | `LoginComponent` | Khách (`guestGuard`) | Đăng nhập bằng email & mật khẩu |
| `/register` | `RegisterComponent` | Khách (`guestGuard`) | Đăng ký tài khoản hội viên mới |
| `/admin/dashboard` | `AdminDashboardComponent` | `ADMIN`, `EMPLOYEE` | KPIs doanh thu/hội viên (`ADMIN`) hoặc lịch lớp & check-in hôm nay (`EMPLOYEE`) |
| `/admin/qr-checkin` | `QrCheckinComponent` | `ADMIN`, `EMPLOYEE` | Quét QR hoặc nhập mã hội viên, hiển thị kết quả Hợp lệ/Từ chối & Check-out |
| `/admin/bookings` | `BookingManagementComponent` | `ADMIN`, `EMPLOYEE` | Danh sách đặt lịch, đặt lịch hộ hội viên, đánh dấu `COMPLETED` / `NO_SHOW`, hủy lịch |
| `/admin/schedule` | `ScheduleManagementComponent` | `ADMIN`, `EMPLOYEE` | Lên lịch lớp Group-X, phân công phòng & HLV, cảnh báo trùng lịch |
| `/admin/payments` | `PaymentManagementComponent` | `ADMIN`, `EMPLOYEE` | Thu tiền trực tiếp (`CASH`/`BANK_TRANSFER`), tạo VietQR, hủy GD chờ, hoàn tiền (`ADMIN`) |
| `/admin/members` | `MemberManagementComponent` | `ADMIN`, `EMPLOYEE` | Quản lý hồ sơ hội viên, gán gói tập mới, khóa/kích hoạt hội viên (`ADMIN`) |
| `/admin/memberships` | `MembershipManagementComponent` | `ADMIN`, `EMPLOYEE` | Theo dõi hợp đồng gói tập (`PENDING`, `ACTIVE`, `EXPIRED`, `CANCELLED`), gia hạn, hủy |
| `/admin/packages` | `PackageManagementComponent` | `ADMIN`, `EMPLOYEE` | Xem danh mục gói tập (`ADMIN` có quyền thêm, sửa, ngừng bán, xóa mềm) |
| `/admin/trainers` | `TrainerManagementComponent` | `ADMIN`, `EMPLOYEE` | Quản lý huấn luyện viên, chuyên môn, xem lịch dạy, xóa mềm (`ADMIN`) |
| `/admin/rooms` | `RoomManagementComponent` | `ADMIN`, `EMPLOYEE` | Quản lý phòng tập, sức chứa, thiết bị, đổi trạng thái bảo trì |
| `/admin/reports` | `ReportAnalyticsComponent` | `ADMIN` | Biểu đồ doanh thu 3/6/12 tháng, thống kê hội viên & lượt check-in 7/14/30 ngày |
| `/admin/staff` | `StaffManagementComponent` | `ADMIN` | Quản lý hồ sơ nhân viên, ca trực, mức lương, trạng thái làm việc |
| `/admin/accounts` | `AccountManagementComponent` | `ADMIN` | Quản lý tài khoản đăng nhập, khóa/mở khóa, phân quyền & đổi mật khẩu |
| `/portal/dashboard` | `MemberPortalDashboardComponent` | `MEMBER`, `ADMIN` | Hero card hội viên, cảnh báo gói sắp hết hạn (`<= 7` ngày), lịch tập & giao dịch gần nhất |
| `/portal/payment` | `MemberPaymentComponent` | `MEMBER`, `ADMIN` | Chọn gói tập đăng ký/gia hạn, modal VietQR tự động kiểm tra trạng thái mỗi 4 giây |
| `/portal/booking` | `MemberBookingComponent` | `MEMBER`, `ADMIN` | Lọc lịch lớp theo 7 ngày tới, xem số chỗ trống và xác nhận đặt lịch |
| `/portal/history` | `MemberHistoryComponent` | `MEMBER`, `ADMIN` | Xem các lớp đã đặt và hủy lịch trước giờ học tối thiểu 2 tiếng |
| `/portal/my-qr` | `MemberMyQrComponent` | `MEMBER`, `ADMIN` | Xem thẻ QR động Base64 từ Backend, xoay mã QR bảo mật, tải ảnh PNG & xem lịch sử vào phòng |
| `/portal/profile` | `MemberProfileComponent` | `MEMBER`, `ADMIN` | Cập nhật thông tin cá nhân, chỉ số cơ thể (`heightCm`, `weightKg`) & đổi mật khẩu |
| `/ai-coach` | `AiCoachPageComponent` | Tất cả đã đăng nhập | Trợ lý AI Coach tư vấn lịch tập & dinh dưỡng (Google Gemini), lưu lịch sử theo tài khoản |

---

## 4. Tài khoản đăng nhập & Cấu hình kết nối Backend (`8081`)

### Tài khoản đăng nhập
- **Quản trị viên (`ADMIN`):**
  - **Email:** `admin@apex.gym`
  - **Mật khẩu:** Cấu hình tại biến `ADMIN_PASSWORD` trong file `backend/.env` (dòng 7–8), được khởi tạo tự động bởi `DataInitializer` khi Backend chạy lần đầu.
- **Nhân viên (`EMPLOYEE`):** Được tạo bởi `ADMIN` trong mục `/admin/staff` hoặc `/admin/accounts`.
- **Hội viên (`MEMBER`):** Tự đăng ký mới tại `/register` hoặc được tạo tại `/admin/members`.

### Cấu hình kết nối Backend (`8081`)

Mặc định cổng `8080` trên máy đang được sử dụng bởi dịch vụ Apache `PEMHTTPD-x64`, do đó Backend Spring Boot chạy trên cổng **`8081`** với context-path `/api`:

- **File môi trường Development (`src/environments/environment.ts`):**
  ```ts
  export const environment = {
    production: false,
    apiUrl: 'http://localhost:8081/api'
  };
  ```
- **File cấu hình Proxy (`proxy.conf.json`):**
  ```json
  {
    "/api": {
      "target": "http://localhost:8081",
      "secure": false,
      "changeOrigin": true
    }
  }
  ```

---

## 5. Hướng dẫn Cài đặt, Chạy & Kiểm thử

### Yêu cầu môi trường
- **Node.js:** `>= 20.x` (khuyến nghị LTS)
- **npm:** `>= 10.x`
- **Backend Spring Boot:** đang chạy tại `http://localhost:8081/api`

### 1. Cài đặt thư viện
```powershell
cd frontend
npm install
```

### 2. Chạy máy chủ phát triển (Development Server)
```powershell
cd frontend
npm start
```
- Truy cập ứng dụng tại: `http://localhost:4200/`
- Ứng dụng tự động reload khi chỉnh sửa mã nguồn.

### 3. Build Production & SSR Bundles
```powershell
cd frontend
npm run build
```
- Kết quả build (Browser + Server SSR bundles) được xuất ra tại thư mục `frontend/dist/frontend`.

### 4. Chạy Unit Tests (Vitest)
```powershell
cd frontend
npm test -- --watch=false
```
