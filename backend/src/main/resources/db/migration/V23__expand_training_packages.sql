-- SELF-30D and PT-30S are already part of the original catalogue.
INSERT INTO dbo.gym_packages (code, name, price, duration_days, duration_months, category, pt_sessions_included, status)
SELECT offer.code, offer.name, offer.price, offer.days, offer.months, offer.category, offer.sessions, 'ACTIVE'
FROM (VALUES
    ('SELF-90D', N'Tự tập 90 ngày', 1350000, 90, 3, 'SELF', 0),
    ('STD-30D', N'Nâng cao 30 ngày', 900000, 30, 1, 'STANDARD', 0),
    ('STD-90D', N'Nâng cao 90 ngày', 2400000, 90, 3, 'STANDARD', 0),
    ('VIP-30D', N'VIP 30 ngày', 2500000, 30, 1, 'PREMIUM', 4),
    ('VIP-90D', N'VIP 90 ngày', 6400000, 90, 3, 'PREMIUM', 10),
    ('PT-01S', N'PT 1-1 · 1 buổi', 400000, 7, 1, 'PT_ONLY', 1),
    ('PT-05S', N'PT 1-1 · 5 buổi', 2000000, 30, 1, 'PT_ONLY', 5),
    ('PT-10S', N'PT 1-1 · 10 buổi', 4000000, 60, 2, 'PT_ONLY', 10)
) AS offer(code, name, price, days, months, category, sessions)
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.gym_packages p
    WHERE p.code=offer.code OR (p.name=offer.name AND p.deleted=0)
);
