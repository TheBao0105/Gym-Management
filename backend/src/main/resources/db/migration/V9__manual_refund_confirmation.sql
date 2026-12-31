ALTER TABLE payments ADD
    refund_request_id NVARCHAR(36) NULL,
    refund_cancel_membership BIT NULL,
    refund_reference NVARCHAR(100) NULL,
    refund_confirmed_by BIGINT NULL REFERENCES users(id);
GO

ALTER TABLE payments DROP CONSTRAINT ck_payments_status;
ALTER TABLE payments ADD CONSTRAINT ck_payments_status
    CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'EXPIRED', 'REVIEW_REQUIRED', 'REFUND_PENDING', 'REFUNDED'));

-- A payment awaiting a manual refund still counts as paid.
DROP INDEX ux_payments_membership_open ON payments;
CREATE UNIQUE INDEX ux_payments_membership_open
    ON payments(membership_id) WHERE status IN ('PENDING', 'SUCCESS', 'REFUND_PENDING');

CREATE UNIQUE INDEX ux_payments_refund_reference
    ON payments(refund_reference) WHERE refund_reference IS NOT NULL;

-- Legacy refunds have no request identifier or receipt.
ALTER TABLE payments ADD CONSTRAINT ck_payments_refund_confirmation CHECK (
    (status <> 'REFUND_PENDING' OR
        (refund_request_id IS NOT NULL AND refund_amount IS NOT NULL AND refund_reason IS NOT NULL
         AND refund_cancel_membership IS NOT NULL AND refunded_at IS NULL AND refund_reference IS NULL))
    AND (status <> 'REFUNDED' OR refund_request_id IS NULL OR
        (refund_reference IS NOT NULL AND refunded_at IS NOT NULL AND refund_confirmed_by IS NOT NULL))
);
