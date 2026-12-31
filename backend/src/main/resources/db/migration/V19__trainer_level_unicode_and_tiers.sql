-- The SQL Server dialect reads enum values as nationalized strings.
ALTER TABLE dbo.trainers DROP CONSTRAINT ck_trainer_level, df_trainer_level;
ALTER TABLE dbo.trainers ALTER COLUMN trainer_level nvarchar(12) NOT NULL;
ALTER TABLE dbo.trainers ADD CONSTRAINT df_trainer_level DEFAULT N'STANDARD' FOR trainer_level;
ALTER TABLE dbo.trainers ADD CONSTRAINT ck_trainer_level
 CHECK (trainer_level IN (N'STANDARD',N'ADVANCED',N'PREMIUM'));
GO
-- Set initial levels only for the original catalogue, never regrade assigned PT bookings.
UPDATE t SET trainer_level=CASE WHEN t.code='PT-01' THEN N'ADVANCED' ELSE N'PREMIUM' END
FROM dbo.trainers t
WHERE t.code IN ('PT-01','PT-03') AND t.user_id IS NULL AND t.trainer_level='STANDARD'
 AND NOT EXISTS (SELECT 1 FROM dbo.schedules s WHERE s.trainer_id=t.id AND s.personal_training=1
                 AND s.status='SCHEDULED' AND s.booked_count>0);
GO
