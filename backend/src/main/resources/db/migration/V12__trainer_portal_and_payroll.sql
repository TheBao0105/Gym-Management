ALTER TABLE users DROP CONSTRAINT ck_users_role;
ALTER TABLE users ADD CONSTRAINT ck_users_role CHECK (role IN ('ADMIN','EMPLOYEE','MEMBER','TRAINER'));

ALTER TABLE trainers ADD user_id BIGINT NULL REFERENCES users(id),
    commission_percent INT NOT NULL CONSTRAINT df_trainer_commission DEFAULT 60,
    no_show_percent INT NOT NULL CONSTRAINT df_trainer_no_show DEFAULT 50,
    bank_bin NVARCHAR(6), bank_account NVARCHAR(19), bank_holder NVARCHAR(100);
GO
CREATE UNIQUE INDEX ux_trainer_login ON trainers(user_id) WHERE user_id IS NOT NULL AND deleted = 0;
ALTER TABLE trainers ADD CONSTRAINT ck_trainer_rates CHECK
    (commission_percent BETWEEN 0 AND 100 AND no_show_percent BETWEEN 0 AND 100);

CREATE TABLE trainer_payouts (
    id BIGINT IDENTITY PRIMARY KEY,
    trainer_id BIGINT NOT NULL REFERENCES trainers(id),
    period_start DATE NOT NULL,
    amount BIGINT NOT NULL CHECK (amount > 0),
    session_count INT NOT NULL CHECK (session_count > 0),
    transfer_code NVARCHAR(20) NOT NULL UNIQUE,
    source_account NVARCHAR(30) NOT NULL,
    bank_bin NVARCHAR(6) NOT NULL, bank_account NVARCHAR(19) NOT NULL, bank_holder NVARCHAR(100) NOT NULL,
    status NVARCHAR(16) NOT NULL CHECK (status IN ('PENDING','REVIEW','MATCHED','PAID','CANCELLED')),
    requested_at DATETIME2 NOT NULL, requested_by BIGINT NOT NULL REFERENCES users(id),
    transaction_id NVARCHAR(100), bank_reference NVARCHAR(100), matched_at DATETIME2,
    closed_at DATETIME2, closed_by BIGINT REFERENCES users(id),
    CONSTRAINT ck_payout_receipt CHECK (status NOT IN ('MATCHED','PAID')
        OR (transaction_id IS NOT NULL AND bank_reference IS NOT NULL AND matched_at IS NOT NULL))
);
CREATE UNIQUE INDEX ux_payout_tx ON trainer_payouts(transaction_id) WHERE transaction_id IS NOT NULL;
CREATE UNIQUE INDEX ux_payout_receipt ON trainer_payouts(bank_reference) WHERE bank_reference IS NOT NULL;
CREATE INDEX ix_payout_trainer_period ON trainer_payouts(trainer_id, period_start);

ALTER TABLE bookings ADD row_version BIGINT NOT NULL CONSTRAINT df_booking_version DEFAULT 0,
    pt_report NVARCHAR(12) CHECK (pt_report IN ('COMPLETED','NO_SHOW')),
    pt_reported_at DATETIME2, pt_confirmed_at DATETIME2, pt_confirmed_by BIGINT REFERENCES users(id),
    pt_override_reason NVARCHAR(500), pt_rating INT CHECK (pt_rating BETWEEN 1 AND 5), pt_feedback NVARCHAR(500),
    pt_base BIGINT, pt_rate INT, pt_attendance_rate INT, pt_commission BIGINT, payout_id BIGINT REFERENCES trainer_payouts(id);
GO
CREATE INDEX ix_booking_payout ON bookings(payout_id) WHERE payout_id IS NOT NULL;
ALTER TABLE bookings ADD CONSTRAINT ck_booking_earning CHECK (
    pt_commission IS NULL OR (pt_membership_id IS NOT NULL AND status IN ('COMPLETED','NO_SHOW')
        AND pt_confirmed_at IS NOT NULL AND pt_confirmed_by IS NOT NULL AND pt_commission >= 0));
