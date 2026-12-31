ALTER TABLE schedules ADD series_id VARCHAR(36) NULL;
GO
CREATE INDEX ix_series_time ON schedules(series_id, start_time) WHERE series_id IS NOT NULL;
CREATE INDEX ix_schedule_attendance ON schedules(status, personal_training, end_time);

ALTER TABLE payments ADD review_refund BIT NOT NULL CONSTRAINT df_review_refund DEFAULT 0;
GO
ALTER TABLE payments DROP CONSTRAINT ck_payments_refund;
ALTER TABLE payments ADD CONSTRAINT ck_payments_refund CHECK (
    (review_refund=0 AND (refund_amount IS NULL OR (refund_amount>0 AND refund_amount<=amount)))
 OR (review_refund=1 AND method='MB_BANK' AND status IN ('REFUND_PENDING','REFUNDED')
     AND received_amount IS NOT NULL AND received_amount>0 AND refund_amount IS NOT NULL
     AND refund_amount=received_amount AND provider_transaction_id IS NOT NULL AND paid_at IS NULL)
);

CREATE TABLE trainer_hours (
    id BIGINT IDENTITY PRIMARY KEY,
    trainer_id BIGINT NOT NULL REFERENCES trainers(id),
    weekday_no TINYINT NULL,
    starts_at DATETIME2 NOT NULL,
    ends_at DATETIME2 NOT NULL,
    CONSTRAINT ck_trainer_hours CHECK (ends_at>starts_at AND
        (weekday_no IS NULL OR (weekday_no BETWEEN 1 AND 7 AND CAST(starts_at AS DATE)=CAST(ends_at AS DATE))))
);
CREATE INDEX ix_hours_trainer ON trainer_hours(trainer_id,weekday_no);

CREATE TABLE gym_notices (
    id BIGINT IDENTITY PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    message NVARCHAR(500) NOT NULL,
    created_at DATETIME2 NOT NULL DEFAULT SYSDATETIME(),
    read_at DATETIME2 NULL
);
CREATE INDEX ix_notices_user ON gym_notices(user_id,id DESC);
CREATE TABLE gym_audit (
    id BIGINT IDENTITY PRIMARY KEY,
    actor_id BIGINT NOT NULL REFERENCES users(id),
    action NVARCHAR(220) NOT NULL,
    occurred_at DATETIME2 NOT NULL DEFAULT SYSDATETIME()
);
CREATE TABLE password_resets (
    user_id BIGINT PRIMARY KEY REFERENCES users(id),
    issued_by BIGINT NOT NULL REFERENCES users(id),
    code_hash VARCHAR(255) NOT NULL,
    expires_at DATETIME2 NOT NULL,
    attempts INT NOT NULL DEFAULT 0
);
