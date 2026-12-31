-- A late cancellation frees the time slot but keeps the reserved PT credit.
ALTER TABLE dbo.bookings ADD late_pt_cancellation BIT NOT NULL
    CONSTRAINT df_booking_late_pt_cancellation DEFAULT 0;
GO
ALTER TABLE dbo.bookings ADD CONSTRAINT ck_booking_late_pt_cancellation
    CHECK (late_pt_cancellation = 0 OR (pt_membership_id IS NOT NULL AND status = 'CANCELLED'));
