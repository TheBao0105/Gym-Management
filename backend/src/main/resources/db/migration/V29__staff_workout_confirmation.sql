ALTER TABLE dbo.check_ins ADD
    workout_confirmed_at datetime2 NULL,
    workout_confirmed_by bigint NULL REFERENCES dbo.users(id);
ALTER TABLE dbo.bookings ADD workout_visit_id bigint NULL REFERENCES dbo.check_ins(id);
GO
ALTER TABLE dbo.check_ins ADD CONSTRAINT ck_visit_workout_confirmation CHECK (
    (workout_confirmed_at IS NULL AND workout_confirmed_by IS NULL)
    OR (workout_confirmed_at IS NOT NULL AND workout_confirmed_by IS NOT NULL
        AND status <> 'DENIED' AND workout_confirmed_at >= check_in_time
        AND (check_out_time IS NULL OR workout_confirmed_at <= check_out_time))
);
CREATE INDEX ix_bookings_workout_visit ON dbo.bookings(workout_visit_id) WHERE workout_visit_id IS NOT NULL;
