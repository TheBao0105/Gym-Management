package com.gymmanagement.enums.payment;

/**
 * Phương thức thanh toán.
 * Hệ thống hiện chỉ tạo giao dịch mới qua MB_BANK (Dynamic QR SePay).
 * Các giá trị CASH, BANK_TRANSFER, VIETQR được giữ lại để đọc dữ liệu lịch sử cũ trong database.
 */
public enum PaymentMethod {
    MB_BANK,
    CASH,
    BANK_TRANSFER,
    VIETQR
}
