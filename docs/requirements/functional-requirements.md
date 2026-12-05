# Đặc tả Yêu cầu Chức năng & Phi chức năng

## 1. Phạm vi hệ thống
- Hệ thống quản lý và đặt lịch cho **một cơ sở phòng Gym duy nhất** (Single-Club, không đa chi nhánh).
- 3 vai trò người dùng được kiểm soát tại Backend bằng Spring Security + JWT:
  - **ADMIN**: Toàn quyền quản trị hệ thống, tài khoản, nhân viên, hội viên, gói tập, membership, phòng tập, HLV, lịch tập, đặt lịch, thanh toán, hoàn tiền, check-in, thống kê doanh thu.
  - **EMPLOYEE**: Quản lý hội viên, xem/hỗ trợ membership, quản lý phòng tập, HLV, lịch tập, đặt lịch, thu tiền trực tiếp tại quầy, quét QR check-in/check-out, xem thống kê vận hành.
  - **MEMBER**: Xem/cập nhật hồ sơ cá nhân, xem gói tập `ACTIVE`, đăng ký/gia hạn gói tập, thanh toán VietQR, đặt/hủy lịch tập (trước ≥ 2 giờ), xem mã QR cá nhân, trò chuyện AI Coach, xem dashboard cá nhân.

## 2. Danh sách 14 Module nghiệp vụ
1. **Authentication & Authorization**: Đăng nhập, đăng ký hội viên, JWT Access Token (15 phút), Refresh Token xoay vòng & thu hồi khi đăng xuất/đổi mật khẩu/khóa tài khoản.
2. **User Management**: Quản lý tài khoản, khóa/mở khóa, phân quyền, tìm kiếm & phân trang.
3. **Employee Management**: Hồ sơ nhân viên (`1–1` với `User`), tạo mới/liên kết tài khoản `EMPLOYEE`, nghỉ việc (`TERMINATED`) tự động khóa tài khoản và thu hồi refresh token.
4. **Member Management**: Hồ sơ hội viên (`1–1` với `User`), `member_code` duy nhất, `checkin_token` ngẫu nhiên, trạng thái `ACTIVE`/`INACTIVE`/`SUSPENDED`.
5. **Gym Package Management**: Mẫu gói tập độc lập với `Membership`, giá `> 0`, thời hạn `> 0`, soft delete khi chưa phát sinh `Membership`.
6. **Membership Management**: Gói hội viên đã mua (snapshot giá, tên, thời hạn), khởi tạo `PENDING`, chỉ kích hoạt `ACTIVE` sau thanh toán, nối tiếp ngày khi gia hạn, tự động chuyển `EXPIRED` qua scheduler.
7. **Room Management**: Quản lý phòng tập (`capacity > 0`), chặn bảo trì/xóa khi còn lịch sắp diễn ra.
8. **Trainer Management**: Quản lý HLV, xem lịch dạy (`/trainers/{id}/schedules`), chặn nghỉ/xóa khi còn lịch dạy.
9. **Schedule Management**: Chặn tạo lịch trong quá khứ, kiểm tra `capacity <= room.capacity`, chặn trùng lịch phòng & trùng lịch HLV.
10. **Booking Management**: Yêu cầu `Membership` `ACTIVE` còn hạn tới ngày tập, dùng `@Transactional` + `PESSIMISTIC_WRITE` chống vượt sức chứa khi đặt đồng thời, chống đặt trùng lịch/trùng khung giờ.
11. **Payment Management & VietQR + SePay**: Tách VietQR (tạo QR chuyển khoản) và SePay webhook (xác thực `Authorization: Apikey`, đối chiếu tài khoản/số tiền/hạn giao dịch, idempotency theo `provider_transaction_id`, lưu `payment_webhook_logs`).
12. **QR Check-in (ZXing)**: Mã QR chỉ chứa token ngẫu nhiên `GYM_QR:<token>` (không lộ PII), hỗ trợ rotate token, kiểm tra `Membership` còn hạn, chống quét trùng, ghi log `DENIED`.
13. **AI Coach (Google Gemini)**: Backend gọi Gemini bằng `GEMINI_API_KEY`, kèm `system_instruction` cấm chẩn đoán y tế, lưu lịch sử `chat_messages`.
14. **Dashboard & Statistics**: Số liệu theo đúng vai trò (`ADMIN`, `EMPLOYEE`, `MEMBER`).
