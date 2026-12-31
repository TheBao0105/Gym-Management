-- Keep the original group pass separate from the PT credit counted by pt_membership_id.
-- Older group reservations did not record the selected pass.
ALTER TABLE bookings ADD group_membership_id BIGINT NULL REFERENCES memberships(id);
GO
ALTER TABLE bookings ADD CONSTRAINT ck_booking_one_membership CHECK (
    pt_membership_id IS NULL OR group_membership_id IS NULL
);
