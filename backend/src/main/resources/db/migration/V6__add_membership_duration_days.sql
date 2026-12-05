/* =====================================================================
   V6 - Bổ sung duration_days snapshot cho bảng memberships
   ===================================================================== */

ALTER TABLE memberships
    ADD duration_days INT NULL CONSTRAINT ck_memberships_duration_days CHECK (duration_days IS NULL OR duration_days > 0);
GO

UPDATE memberships
SET duration_days = duration_months * 30
WHERE duration_days IS NULL;
GO

ALTER TABLE memberships
    ALTER COLUMN duration_days INT NOT NULL;
GO
