-- A PT visit can be confirmed by staff after the actual departure.
ALTER TABLE dbo.check_ins DROP CONSTRAINT ck_visit_workout_confirmation;
ALTER TABLE dbo.check_ins WITH CHECK ADD CONSTRAINT ck_visit_workout_confirmation CHECK (
    (workout_confirmed_at IS NULL AND workout_confirmed_by IS NULL)
    OR (workout_confirmed_at IS NOT NULL AND workout_confirmed_by IS NOT NULL
        AND status <> 'DENIED' AND workout_confirmed_at >= check_in_time
        AND (check_out_time IS NULL OR workout_confirmed_at <= check_out_time
             OR (status = 'CHECKED_OUT' AND check_out_time > check_in_time)))
);
