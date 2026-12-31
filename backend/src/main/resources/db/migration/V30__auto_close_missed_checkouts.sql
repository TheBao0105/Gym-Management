ALTER TABLE dbo.check_ins DROP CONSTRAINT ck_checkins_status;
ALTER TABLE dbo.check_ins WITH CHECK ADD CONSTRAINT ck_checkins_status CHECK (
    status IN ('CHECKED_IN', 'CHECKED_OUT', 'DENIED')
    OR (status = 'AUTO_CLOSED' AND check_out_time IS NULL)
);
