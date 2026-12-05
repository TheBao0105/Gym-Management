/* =====================================================================
   V5 - Bổ sung duration_days, deleted_at và unique index tên gói tập
   ===================================================================== */

ALTER TABLE gym_packages
    ADD duration_days INT       NULL CONSTRAINT ck_packages_duration_days CHECK (duration_days IS NULL OR duration_days > 0),
        deleted_at    DATETIME2 NULL;
GO

UPDATE gym_packages
SET duration_days = duration_months * 30
WHERE duration_days IS NULL;
GO

ALTER TABLE gym_packages
    ALTER COLUMN duration_days INT NOT NULL;
GO

CREATE UNIQUE INDEX ux_packages_name_active ON gym_packages(name) WHERE deleted = 0;
CREATE INDEX ix_packages_status_deleted ON gym_packages(status, deleted);
GO
