/* =====================================================================
   V7 - Nâng cấp bảng payments & payment_webhook_logs cho MB Bank + SePay
   - Chuyển số tiền VND (amount, received_amount, refund_amount) sang BIGINT
   - Bổ sung phương thức MB_BANK (giữ tương thích dữ liệu lịch sử CASH/VIETQR)
   - Bổ sung trạng thái REVIEW_REQUIRED cho giao dịch bất thường cần đối soát
   - Bổ sung package_id, qr_code_url, bank_code, bank_account_name, bank_reference_code
   - Bổ sung UNIQUE index chống xử lý trùng mã giao dịch ngân hàng
   - Bổ sung cột lưu chữ ký HMAC và timestamp trong payment_webhook_logs
   ===================================================================== */

/* 1. Tạm gỡ các CHECK constraint phụ thuộc vào cột tiền và enum của payments */
ALTER TABLE payments DROP CONSTRAINT ck_payments_amount;
ALTER TABLE payments DROP CONSTRAINT ck_payments_refund;
ALTER TABLE payments DROP CONSTRAINT ck_payments_method;
ALTER TABLE payments DROP CONSTRAINT ck_payments_status;
GO

/* 2. Làm tròn an toàn các giá trị hiện có trước khi chuyển sang BIGINT (VND) */
UPDATE payments
SET amount          = ROUND(amount, 0),
    received_amount = CASE WHEN received_amount IS NOT NULL THEN ROUND(received_amount, 0) ELSE NULL END,
    refund_amount   = CASE WHEN refund_amount IS NOT NULL THEN ROUND(refund_amount, 0) ELSE NULL END;
GO

/* 3. Chuyển kiểu dữ liệu tiền tệ VND sang BIGINT */
ALTER TABLE payments ALTER COLUMN amount BIGINT NOT NULL;
ALTER TABLE payments ALTER COLUMN received_amount BIGINT NULL;
ALTER TABLE payments ALTER COLUMN refund_amount BIGINT NULL;
GO

/* 4. Tạo lại các CHECK constraint với MB_BANK và REVIEW_REQUIRED (giữ lịch sử cũ) */
ALTER TABLE payments ADD CONSTRAINT ck_payments_amount
    CHECK (amount > 0);

ALTER TABLE payments ADD CONSTRAINT ck_payments_refund
    CHECK (refund_amount IS NULL OR (refund_amount > 0 AND refund_amount <= amount));

ALTER TABLE payments ADD CONSTRAINT ck_payments_method
    CHECK (method IN ('MB_BANK', 'CASH', 'BANK_TRANSFER', 'VIETQR'));

ALTER TABLE payments ADD CONSTRAINT ck_payments_status
    CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'EXPIRED', 'REVIEW_REQUIRED', 'REFUNDED'));
GO

/* 5. Bổ sung các cột phục vụ Dynamic QR MB Bank & đối soát giao dịch */
ALTER TABLE payments ADD
    package_id          BIGINT         NULL,
    qr_code_url         NVARCHAR(1000) NULL,
    bank_code           NVARCHAR(30)   NULL,
    bank_account_name   NVARCHAR(150)  NULL,
    bank_reference_code NVARCHAR(100)  NULL;
GO

ALTER TABLE payments ADD CONSTRAINT fk_payments_package
    FOREIGN KEY (package_id) REFERENCES gym_packages(id);
GO

/* Đồng bộ package_id cho các bản ghi lịch sử đã có */
UPDATE p
SET p.package_id = m.package_id
FROM payments p
INNER JOIN memberships m ON m.id = p.membership_id
WHERE p.package_id IS NULL;
GO

/* 6. Ràng buộc UNIQUE chống xử lý trùng mã giao dịch ngân hàng / SePay */
CREATE UNIQUE INDEX ux_payments_provider_tx_unique
    ON payments(provider_transaction_id)
    WHERE provider_transaction_id IS NOT NULL;
GO

/* 7. Nâng cấp bảng payment_webhook_logs phục vụ audit HMAC-SHA256 & Anti-Replay */
ALTER TABLE payment_webhook_logs DROP CONSTRAINT ck_webhook_result;
GO

ALTER TABLE payment_webhook_logs ADD
    signature         NVARCHAR(200) NULL,
    webhook_timestamp BIGINT        NULL;
GO

ALTER TABLE payment_webhook_logs ADD CONSTRAINT ck_webhook_result
    CHECK (result IN (
        'PROCESSED',
        'DUPLICATE',
        'IGNORED',
        'UNAUTHORIZED',
        'REPLAY_REJECTED',
        'PAYMENT_NOT_FOUND',
        'AMOUNT_MISMATCH',
        'ACCOUNT_MISMATCH',
        'INVALID_STATE',
        'REVIEW_REQUIRED',
        'ERROR'
    ));
GO
