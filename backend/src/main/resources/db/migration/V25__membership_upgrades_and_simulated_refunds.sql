ALTER TABLE memberships ADD
    upgrade_credit BIGINT NULL,
    cancellation_requested_at DATETIME2 NULL;
GO
ALTER TABLE memberships ADD CONSTRAINT ck_membership_upgrade_credit CHECK (
    upgrade_credit IS NULL OR (upgrade_credit > 0 AND renewed_from_id IS NOT NULL AND pt_only = 0)
);

ALTER TABLE payments ADD simulated_refund BIT NOT NULL CONSTRAINT df_payment_simulated_refund DEFAULT 0;
GO
ALTER TABLE payments ADD CONSTRAINT ck_payment_simulated_refund CHECK (
    simulated_refund = 0 OR (status = 'REFUNDED' AND refund_confirmed_by IS NOT NULL
        AND refund_amount IS NOT NULL AND refunded_at IS NOT NULL AND refund_reference IS NOT NULL
        AND refund_transaction_id IS NULL AND refund_transfer_code IS NULL)
);
