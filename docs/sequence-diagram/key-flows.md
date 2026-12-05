# Sequence Diagrams – Các luồng nghiệp vụ chính

## 1. Đăng nhập & Làm mới JWT Token
```mermaid
sequenceDiagram
    actor User
    participant FE as Angular Client
    participant AC as AuthController
    participant AS as AuthService
    participant DB as SQL Server

    User->>FE: Nhập email + mật khẩu
    FE->>AC: POST /api/auth/login
    AC->>AS: login(LoginRequest)
    AS->>DB: Xác thực User + BCrypt + lưu SHA-256(refreshToken)
    DB-->>AS: User + RefreshToken
    AS-->>FE: 200 OK (accessToken JWT, refreshToken)
    FE->>AC: GET /api/auth/me (Authorization: Bearer accessToken)
    AC-->>FE: 200 OK (UserSummaryResponse)
```

## 2. Đặt lịch tập chống vượt sức chứa (Pessimistic Lock)
```mermaid
sequenceDiagram
    actor Member
    participant BC as BookingController
    participant BS as BookingService
    participant DB as SQL Server

    Member->>BC: POST /api/bookings {scheduleId}
    BC->>BS: createBooking(request)
    BS->>DB: Kiểm tra Member ACTIVE & Membership ACTIVE còn hạn
    BS->>DB: SELECT ... WITH (UPDLOCK) schedules WHERE id = scheduleId
    alt Hết chỗ hoặc trùng lịch/giờ
        BS-->>BC: Throw ConflictException (409)
    else Còn chỗ & hợp lệ
        BS->>DB: UPDATE schedules SET booked_count = booked_count + 1
        BS->>DB: INSERT bookings (status = BOOKED)
        BS-->>BC: 201 Created (BookingResponse)
    end
```

## 3. Thanh toán VietQR & Xác thực SePay Webhook
```mermaid
sequenceDiagram
    actor Member
    participant PC as PaymentController
    participant PS as PaymentService
    participant VQ as VietQrService
    participant SePay as SePay Webhook
    participant WH as PaymentWebhookService
    participant MS as MembershipService
    participant DB as SQL Server

    Member->>PC: POST /api/payments/create-qr {membershipId}
    PC->>PS: createQrPayment()
    PS->>DB: INSERT payments (PENDING, paymentCode, expiresAt)
    PS->>VQ: buildQrImageUrl(amount, paymentCode)
    PS-->>Member: 201 Created (paymentCode, qrImageUrl)
    Member->>SePay: Quét QR & chuyển khoản ngân hàng
    SePay->>WH: POST /api/payments/webhook/sepay (Authorization: Apikey)
    WH->>WH: Kiểm tra Apikey + Idempotency + Số tài khoản + Số tiền
    alt Không hợp lệ
        WH->>DB: INSERT payment_webhook_logs (UNAUTHORIZED / MISMATCH)
        WH-->>SePay: 401 / 200 (không kích hoạt Membership)
    else Hợp lệ
        WH->>DB: UPDATE payments SET status = SUCCESS
        WH->>MS: activateMembership(membershipId)
        MS->>DB: UPDATE memberships SET status = ACTIVE, start_date, end_date
        WH->>DB: INSERT payment_webhook_logs (PROCESSED)
        WH-->>SePay: 200 OK (PROCESSED)
    end
```

## 4. QR Check-in bằng ZXing
```mermaid
sequenceDiagram
    actor Member
    actor Staff as Employee/Admin
    participant CC as CheckInController
    participant CS as CheckInService
    participant ZX as QrCodeService (ZXing)
    participant DB as SQL Server

    Member->>CC: GET /api/checkin/my-qr
    CC->>CS: getMyQr()
    CS->>ZX: generateBase64DataUri("GYM_QR:" + checkinToken)
    CS-->>Member: 200 OK (PNG Base64 QR)
    Staff->>CC: POST /api/checkin/scan {code}
    CC->>CS: scanCheckIn()
    CS->>DB: Tìm Member theo checkin_token & kiểm tra Membership ACTIVE
    alt Tài khoản khóa / hết hạn / quét trùng
        CS->>DB: INSERT check_ins (DENIED)
        CS-->>Staff: 200 OK (allowed=false, denialReason)
    else Hợp lệ
        CS->>DB: INSERT check_ins (CHECKED_IN)
        CS-->>Staff: 200 OK (allowed=true, CHECKED_IN)
    end
```
