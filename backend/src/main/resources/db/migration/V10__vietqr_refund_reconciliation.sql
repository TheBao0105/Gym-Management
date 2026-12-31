ALTER TABLE payments ADD
    refund_bank_bin NVARCHAR(6) NULL,
    refund_account_no NVARCHAR(19) NULL,
    refund_transfer_code NVARCHAR(20) NULL,
    refund_requested_at DATETIME2 NULL,
    refund_requested_by BIGINT NULL REFERENCES users(id),
    refund_transaction_id NVARCHAR(100) NULL;
GO

CREATE UNIQUE INDEX ux_payments_refund_transfer_code ON payments(refund_transfer_code)
    WHERE refund_transfer_code IS NOT NULL;
CREATE UNIQUE INDEX ux_payments_refund_transaction ON payments(refund_transaction_id)
    WHERE refund_transaction_id IS NOT NULL;

-- Preserve historical confirmations. A QR refund requires evidence from the bank.
ALTER TABLE payments DROP CONSTRAINT ck_payments_refund_confirmation;
ALTER TABLE payments ADD CONSTRAINT ck_payments_refund_confirmation CHECK (
    (status <> 'REFUND_PENDING' OR
        (refund_request_id IS NOT NULL AND refund_amount IS NOT NULL AND refund_reason IS NOT NULL
         AND refund_cancel_membership IS NOT NULL AND refunded_at IS NULL AND refund_reference IS NULL))
    AND (status <> 'REFUNDED' OR refund_request_id IS NULL OR
        (refund_reference IS NOT NULL AND refunded_at IS NOT NULL
         AND (refund_confirmed_by IS NOT NULL OR refund_transaction_id IS NOT NULL)))
    AND (refund_transfer_code IS NULL OR
        (method = 'MB_BANK' AND refund_account_no IS NOT NULL AND refund_bank_bin IS NOT NULL
         AND refund_requested_at IS NOT NULL AND refund_requested_by IS NOT NULL AND refund_request_id IS NOT NULL
         AND (status = 'REFUND_PENDING' OR (status = 'REFUNDED' AND refund_transaction_id IS NOT NULL))))
    AND (refund_transaction_id IS NULL OR (refund_transfer_code IS NOT NULL AND status = 'REFUNDED'))
);
