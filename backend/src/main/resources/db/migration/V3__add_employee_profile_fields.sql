/* =====================================================================
   V3 - Bổ sung thông tin hồ sơ cá nhân cho bảng employees
   ===================================================================== */

ALTER TABLE employees
    ADD gender        NVARCHAR(10)  NULL CONSTRAINT ck_employees_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER')),
        date_of_birth DATE          NULL,
        address       NVARCHAR(255) NULL;
GO

CREATE INDEX ix_employees_status ON employees(status);
CREATE INDEX ix_employees_position ON employees(position);
GO
