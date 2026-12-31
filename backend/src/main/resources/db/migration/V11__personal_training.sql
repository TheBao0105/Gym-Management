ALTER TABLE schedules ADD personal_training BIT NOT NULL CONSTRAINT df_schedule_pt DEFAULT 0;
ALTER TABLE memberships ADD pt_only BIT NOT NULL CONSTRAINT df_membership_pt_only DEFAULT 0,
    pt_sessions_included INT NOT NULL CONSTRAINT df_membership_pt DEFAULT 0;
ALTER TABLE bookings ADD pt_membership_id BIGINT NULL REFERENCES memberships(id);
GO

ALTER TABLE schedules ADD CONSTRAINT ck_schedule_pt
    CHECK (personal_training = 0 OR (trainer_id IS NOT NULL AND capacity = 1));
CREATE INDEX ix_booking_pt_usage ON bookings(pt_membership_id, status) WHERE pt_membership_id IS NOT NULL;

-- Existing contracts predate the snapshot. Use the linked package for the initial allowance.
UPDATE m SET pt_only = CASE WHEN p.category = 'PT_ONLY' THEN 1 ELSE 0 END,
    pt_sessions_included = p.pt_sessions_included
FROM memberships m JOIN gym_packages p ON p.id = m.package_id;
