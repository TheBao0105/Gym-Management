-- Hibernate uses nationalized strings for SQL Server. Preserve existing series identifiers.
DROP INDEX ix_series_time ON schedules;
ALTER TABLE schedules ALTER COLUMN series_id NVARCHAR(36) NULL;
CREATE INDEX ix_series_time ON schedules(series_id, start_time) WHERE series_id IS NOT NULL;
