ALTER TABLE memberships ADD cancellation_request_reason NVARCHAR(500) NULL, frozen_until DATE NULL;
ALTER TABLE bookings ADD present_at DATETIME2 NULL, present_by BIGINT NULL REFERENCES users(id);

CREATE TABLE class_waitlist (
    schedule_id BIGINT NOT NULL REFERENCES schedules(id) ON DELETE CASCADE,
    member_id BIGINT NOT NULL REFERENCES members(id) ON DELETE CASCADE,
    PRIMARY KEY (schedule_id, member_id)
);

ALTER TABLE payments ADD adjustment_amount BIGINT NULL, adjustment_note NVARCHAR(500) NULL,
    adjusted_at DATETIME2 NULL, adjusted_by BIGINT NULL REFERENCES users(id);
GO
ALTER TABLE payments ADD CONSTRAINT ck_payment_adjustment CHECK
    (adjustment_amount IS NULL OR (adjustment_amount >= 0 AND adjustment_amount <= received_amount
      AND adjustment_note IS NOT NULL AND adjusted_at IS NOT NULL AND adjusted_by IS NOT NULL));
