ALTER TABLE dbo.memberships ADD
    confirmation_required bit NOT NULL CONSTRAINT df_membership_confirmation_required DEFAULT 0,
    member_confirmed_at datetime2 NULL,
    order_expires_at datetime2 NULL;
GO

-- Preserve existing paid entitlements and previously issued, still valid payment windows.
UPDATE ms
SET order_expires_at = DATEADD(hour, 24, ms.created_at),
    confirmation_required = CASE WHEN u.role IN ('ADMIN','EMPLOYEE')
        AND NOT EXISTS (
            SELECT 1 FROM dbo.payments p WHERE p.membership_id=ms.id
            AND (p.status IN ('SUCCESS','REVIEW_REQUIRED','REFUND_PENDING')
                OR (p.status='PENDING' AND p.expires_at>SYSDATETIME())
                OR p.paid_at IS NOT NULL OR p.received_amount>0)
        ) THEN 1 ELSE 0 END
FROM dbo.memberships ms
LEFT JOIN dbo.users u ON u.id=ms.created_by_user_id
WHERE ms.status='PENDING';
GO

CREATE INDEX ix_memberships_pending_deadline ON dbo.memberships(order_expires_at,id)
    INCLUDE(member_id) WHERE status='PENDING';
