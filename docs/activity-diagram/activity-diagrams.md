# Activity Diagrams

## 1. Luồng Thanh toán VietQR & Kích hoạt Membership
```mermaid
flowchart TD
    A["Hội viên chọn GymPackage ACTIVE"] --> B["Tạo Membership (PENDING)"]
    B --> C["Gọi POST /api/payments/create-qr"]
    C --> D["Tạo Payment (PENDING, paymentCode, expiresAt) + URL VietQR"]
    D --> E["Hội viên chuyển khoản qua app ngân hàng"]
    E --> F["SePay gửi Webhook tới /api/payments/webhook/sepay"]
    F --> G{"Apikey hợp lệ?"}
    G -- "Không" --> H["Ghi log UNAUTHORIZED (401)"]
    G -- "Có" --> I{"Đã xử lý txId trước đó?"}
    I -- "Có" --> J["Ghi log DUPLICATE (idempotent)"]
    I -- "Không" --> K{"Khớp STK, chưa hết hạn, đúng số tiền?"}
    K -- "Không" --> L["Ghi log MISMATCH/INVALID_STATE - Không kích hoạt"]
    K -- "Có" --> M["Cập nhật Payment = SUCCESS"]
    M --> N["Kích hoạt Membership = ACTIVE (startDate, endDate)"]
    N --> O["Ghi log PROCESSED"]
```

## 2. Luồng Đặt lịch tập
```mermaid
flowchart TD
    S1["Hội viên chọn lịch tập"] --> S2{"Member ACTIVE & có Membership ACTIVE?"}
    S2 -- "Không" --> E1["400 Bad Request"]
    S2 -- "Có" --> S3["Khóa bản ghi Schedule (PESSIMISTIC_WRITE)"]
    S3 --> S4{"Lịch SCHEDULED, tương lai & Membership còn hạn tới ngày tập?"}
    S4 -- "Không" --> E2["400 Bad Request"]
    S4 -- "Có" --> S5{"Không trùng lịch / trùng giờ & còn chỗ?"}
    S5 -- "Không" --> E3["409 Conflict"]
    S5 -- "Có" --> S6["bookedCount + 1 & tạo Booking (BOOKED)"]
```
