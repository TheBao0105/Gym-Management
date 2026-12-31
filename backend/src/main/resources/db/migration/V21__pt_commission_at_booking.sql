ALTER TABLE bookings ADD pt_no_show_rate INT NULL, pt_hourly_rate NUMERIC(15,2) NULL;
ALTER TABLE bookings DROP CONSTRAINT ck_booking_earning;
GO
ALTER TABLE bookings ADD CONSTRAINT ck_booking_earning CHECK (
    pt_commission IS NULL OR (pt_membership_id IS NOT NULL AND pt_commission >= 0 AND (
        (status = 'BOOKED' AND pt_confirmed_at IS NULL AND pt_confirmed_by IS NULL
            AND pt_rate IS NOT NULL AND pt_rate BETWEEN 0 AND 100
            AND pt_no_show_rate IS NOT NULL AND pt_no_show_rate BETWEEN 0 AND 100
            AND pt_base IS NOT NULL AND pt_base >= 0 AND pt_attendance_rate = 100)
        OR (status IN ('COMPLETED','NO_SHOW') AND pt_confirmed_at IS NOT NULL AND pt_confirmed_by IS NOT NULL)
    )));

-- Open reservations predate the rate snapshot. Leave closed and settled lessons intact.
UPDATE b SET pt_base = ROUND(v.base_amount, 0), pt_rate = t.commission_percent,
    pt_hourly_rate = CASE WHEN m.pt_only = 0 THEN t.hourly_rate END,
    pt_no_show_rate = t.no_show_percent, pt_attendance_rate = 100,
    pt_commission = ROUND(v.base_amount * t.commission_percent / 100, 0),
    row_version = b.row_version + 1
FROM bookings b
JOIN schedules s ON s.id = b.schedule_id
JOIN trainers t ON t.id = s.trainer_id
JOIN memberships m ON m.id = b.pt_membership_id AND m.member_id = b.member_id
CROSS APPLY (SELECT CAST(CASE WHEN m.pt_only = 1
    THEN m.price_at_purchase / NULLIF(m.pt_sessions_included, 0)
    ELSE t.hourly_rate * DATEDIFF(SECOND, s.start_time, s.end_time) / 3600
    END AS DECIMAL(24,8))) v(base_amount)
WHERE b.status = 'BOOKED' AND b.pt_commission IS NULL AND b.payout_id IS NULL
    AND s.personal_training = 1 AND s.status <> 'CANCELLED'
    AND m.pt_sessions_included > 0 AND (m.pt_only = 1 OR t.hourly_rate > 0)
    AND m.status IN ('ACTIVE','EXPIRED') AND CAST(s.start_time AS DATE) BETWEEN m.start_date AND m.end_date
    AND EXISTS (SELECT 1 FROM payments p WHERE p.membership_id = m.id AND p.member_id = m.member_id
        AND p.status = 'SUCCESS' AND p.paid_at IS NOT NULL AND p.received_amount = p.amount
        AND p.amount = ROUND(m.price_at_purchase, 0));
