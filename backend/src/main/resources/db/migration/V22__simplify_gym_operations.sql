-- NULL distinguishes pre-upgrade reservations and unconfigured trainers from a deliberate zero rate.
ALTER TABLE dbo.trainers ADD session_rate BIGINT NULL
    CONSTRAINT ck_trainer_session_rate CHECK (session_rate >= 0);
ALTER TABLE dbo.bookings ADD pt_session_rate BIGINT NULL,
    pt_trainer_id BIGINT NULL CONSTRAINT fk_booking_pt_trainer REFERENCES dbo.trainers(id);
GO
ALTER TABLE dbo.bookings ADD CONSTRAINT ck_booking_pt_snapshot CHECK (
    (pt_session_rate IS NULL AND pt_trainer_id IS NULL)
    OR (pt_session_rate IS NOT NULL AND pt_session_rate >= 0 AND pt_trainer_id IS NOT NULL
        AND pt_membership_id IS NOT NULL AND pt_commission IS NULL AND payout_id IS NULL
        AND (status <> 'COMPLETED' OR (pt_confirmed_at IS NOT NULL AND pt_confirmed_by IS NOT NULL)))
);

-- SELF is sold as Basic. BASIC retains its original PT entitlement on existing contracts.
ALTER TABLE dbo.gym_packages DROP CONSTRAINT ck_packages_category;
ALTER TABLE dbo.gym_packages WITH CHECK ADD CONSTRAINT ck_packages_category CHECK
    (category IS NULL OR category IN ('SELF','BASIC','SILVER','GOLD','DIAMOND','PT_ONLY','STANDARD','PREMIUM'));
ALTER TABLE dbo.gym_packages ADD CONSTRAINT ck_packages_new_sessions CHECK
    ((category <> 'STANDARD' OR pt_sessions_included = 0)
     AND (category <> 'PREMIUM' OR pt_sessions_included > 0));
ALTER TABLE dbo.memberships DROP CONSTRAINT ck_membership_access;
ALTER TABLE dbo.memberships WITH CHECK ADD CONSTRAINT ck_membership_access CHECK
    (access_category IN ('SELF','BASIC','SILVER','GOLD','DIAMOND','PT_ONLY','STANDARD','PREMIUM'));
