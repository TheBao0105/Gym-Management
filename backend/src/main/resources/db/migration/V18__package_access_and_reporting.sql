ALTER TABLE dbo.gym_packages DROP CONSTRAINT ck_packages_category;
ALTER TABLE dbo.gym_packages ADD CONSTRAINT ck_packages_category CHECK
 (category IS NULL OR category IN ('SELF','BASIC','SILVER','GOLD','DIAMOND','PT_ONLY'));
ALTER TABLE dbo.gym_packages ADD CONSTRAINT ck_self_no_extras CHECK
 (category <> 'SELF' OR (pt_sessions_included=0 AND allow_sauna=0 AND allow_guests=0));
ALTER TABLE dbo.trainers ADD trainer_level varchar(12) NOT NULL
 CONSTRAINT df_trainer_level DEFAULT 'STANDARD'
 CONSTRAINT ck_trainer_level CHECK (trainer_level IN ('STANDARD','ADVANCED','PREMIUM'));
ALTER TABLE dbo.memberships ADD access_category nvarchar(20) NULL
 CONSTRAINT ck_membership_access CHECK (access_category IN ('SELF','BASIC','SILVER','GOLD','DIAMOND','PT_ONLY'));
ALTER TABLE dbo.members ADD exclude_from_statistics bit NOT NULL
 CONSTRAINT df_exclude_from_statistics DEFAULT 0;
GO

-- Preserve paid contracts. Legacy uncategorised passes keep their existing class access.
UPDATE m SET access_category = CASE WHEN m.pt_only=1 THEN 'PT_ONLY' ELSE p.category END
FROM dbo.memberships m JOIN dbo.gym_packages p ON p.id=m.package_id;
UPDATE dbo.members SET exclude_from_statistics=1
 WHERE deleted=1 AND member_code IN ('APX-CI-01','APX-CI-02');

IF NOT EXISTS (SELECT 1 FROM dbo.gym_packages WHERE code='SELF-30D')
 INSERT INTO dbo.gym_packages(code,name,description,price,duration_days,duration_months,category,status)
 VALUES ('SELF-30D',N'Tự tập 30 ngày',N'Tự tập trên sàn tạ và khu cardio. Không bao gồm lớp nhóm, PT hoặc sauna.',
         500000,30,1,'SELF','ACTIVE');
GO
