# Database Design – Gym Management System

Hệ quản trị cơ sở dữ liệu: **Microsoft SQL Server** (`gym_management`).

Quản lý phiên bản schema bằng **Flyway** (`backend/src/main/resources/db/migration/`). Hibernate chạy ở chế độ `spring.jpa.hibernate.ddl-auto=validate` (không tự tạo hoặc sửa bảng).

## Danh sách Flyway Migrations

| Phiên bản | File | Nội dung |
|---|---|---|
| `V1` | [V1__initial_schema.sql](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/src/main/resources/db/migration/V1__initial_schema.sql) | Tạo 14 bảng lõi, khóa chính, khóa ngoại, unique constraints, CHECK constraints và indexes |
| `V2` | [V2__seed_data.sql](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/src/main/resources/db/migration/V2__seed_data.sql) | Seed dữ liệu mẫu: 5 gói tập (`gym_packages`), 5 phòng (`rooms`), 3 HLV (`trainers`) |
| `V3` | [V3__add_employee_profile_fields.sql](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/src/main/resources/db/migration/V3__add_employee_profile_fields.sql) | Bổ sung `gender`, `date_of_birth`, `address` cho `employees` |
| `V4` | [V4__add_member_join_date_and_status.sql](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/src/main/resources/db/migration/V4__add_member_join_date_and_status.sql) | Bổ sung `join_date`, `status` cho `members` |
| `V5` | [V5__add_package_duration_days_and_deleted_at.sql](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/src/main/resources/db/migration/V5__add_package_duration_days_and_deleted_at.sql) | Bổ sung `duration_days`, `deleted_at` và unique index tên gói đang hoạt động cho `gym_packages` |
| `V6` | [V6__add_membership_duration_days.sql](file:///c:/Users/Asus/OneDrive/Documents/da/Gym-Management/backend/src/main/resources/db/migration/V6__add_membership_duration_days.sql) | Bổ sung snapshot `duration_days` cho `memberships` |

> Tài khoản `ADMIN` không seed trong SQL; được tạo bởi `DataInitializer` khi khởi động từ biến môi trường `ADMIN_EMAIL` / `ADMIN_PASSWORD` và mã hóa bằng BCrypt.

## Từ điển bảng

| # | Bảng | Vai trò | Quan hệ chính |
|---|---|---|---|
| 1 | `users` | Tài khoản đăng nhập, vai trò (`ADMIN`, `EMPLOYEE`, `MEMBER`), trạng thái | `1–1` `employees`, `1–1` `members`, `1–N` `refresh_tokens` |
| 2 | `refresh_tokens` | Lưu SHA-256 hash refresh token, hỗ trợ xoay vòng & thu hồi | `N–1` `users` |
| 3 | `employees` | Hồ sơ nhân viên (mã NV, chức vụ, ca làm, lương, ngày vào làm) | `1–1` `users` |
| 4 | `members` | Hồ sơ hội viên + `checkin_token` ngẫu nhiên cho QR Check-in | `1–1` `users`, `1–N` `memberships`, `bookings`, `check_ins` |
| 5 | `gym_packages` | Mẫu gói tập do phòng Gym tạo (tên, giá, thời hạn, quyền lợi) | `1–N` `memberships` |
| 6 | `memberships` | Lần đăng ký gói tập cụ thể của hội viên (snapshot giá/tên/thời hạn) | `N–1` `members`, `gym_packages`; tự tham chiếu `renewed_from_id` |
| 7 | `rooms` | Các phòng tập bên trong cơ sở Gym duy nhất | `1–N` `schedules` |
| 8 | `trainers` | Huấn luyện viên cá nhân / lớp học | `1–N` `schedules` |
| 9 | `schedules` | Lịch tập cụ thể (`start_time`, `end_time`, `capacity`, `booked_count`) | `N–1` `rooms`, `trainers`; `1–N` `bookings` |
| 10 | `bookings` | Đặt lịch tập (`BOOKED`, `CANCELLED`, `COMPLETED`, `NO_SHOW`) | `N–1` `members`, `schedules` |
| 11 | `payments` | Giao dịch thanh toán (`CASH`, `BANK_TRANSFER`, `VIETQR`) | `N–1` `memberships`, `members` |
| 12 | `payment_webhook_logs` | Nhật ký toàn bộ webhook SePay nhận được (kể cả lỗi/unauthorized) | `N–1` `payments` |
| 13 | `check_ins` | Nhật ký vào/ra phòng Gym (`CHECKED_IN`, `CHECKED_OUT`, `DENIED`) | `N–1` `members`, `memberships`, `bookings` |
| 14 | `chat_messages` | Lịch sử trò chuyện AI Coach theo người dùng | `N–1` `users` |
