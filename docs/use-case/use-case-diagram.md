# Use Case Diagram – Gym Management System

```mermaid
flowchart LR
    Admin["Quản trị viên (ADMIN)"]
    Emp["Nhân viên (EMPLOYEE)"]
    Member["Hội viên (MEMBER)"]
    Sepay["Cổng SePay Webhook"]

    subgraph System["Gym Management System (Single-Club)"]
        UC1(["Đăng nhập / Refresh / Đổi MK"])
        UC2(["Quản lý Tài khoản & Nhân viên"])
        UC3(["Quản lý Hội viên"])
        UC4(["Quản lý Gói tập (GymPackage)"])
        UC5(["Đăng ký & Gia hạn Membership"])
        UC6(["Quản lý Phòng, HLV, Lịch tập"])
        UC7(["Đặt & Hủy Lịch tập"])
        UC8(["Thanh toán tại quầy / Hoàn tiền"])
        UC9(["Tạo mã VietQR thanh toán"])
        UC10(["Xác thực Webhook & Kích hoạt gói"])
        UC11(["Lấy mã QR cá nhân / Rotate QR"])
        UC12(["Quét QR Check-in / Check-out"])
        UC13(["Chat AI Coach (Gemini)"])
        UC14(["Xem Dashboard & Thống kê"])
    end

    Admin --> UC1
    Admin --> UC2
    Admin --> UC3
    Admin --> UC4
    Admin --> UC5
    Admin --> UC6
    Admin --> UC7
    Admin --> UC8
    Admin --> UC12
    Admin --> UC14

    Emp --> UC1
    Emp --> UC3
    Emp --> UC5
    Emp --> UC6
    Emp --> UC7
    Emp --> UC8
    Emp --> UC12
    Emp --> UC14

    Member --> UC1
    Member --> UC5
    Member --> UC7
    Member --> UC9
    Member --> UC11
    Member --> UC13
    Member --> UC14

    Sepay --> UC10
```
