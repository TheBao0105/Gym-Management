/* =====================================================================
   V4 - Bổ sung join_date và status cho bảng members
   ===================================================================== */

ALTER TABLE members
    ADD join_date DATE         NOT NULL CONSTRAINT df_members_join_date DEFAULT CAST(SYSDATETIME() AS DATE),
        status    NVARCHAR(20) NOT NULL CONSTRAINT df_members_status DEFAULT 'ACTIVE'
            CONSTRAINT ck_members_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'SUSPENDED'));
GO

CREATE INDEX ix_members_status ON members(status);
CREATE INDEX ix_members_gender ON members(gender);
CREATE INDEX ix_members_deleted ON members(deleted);
GO
