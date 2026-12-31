-- Sauna is a tier benefit. PT-only entry is restricted to a scheduled lesson.
UPDATE dbo.gym_packages
SET allow_sauna=CASE WHEN category IN ('SILVER','GOLD','DIAMOND') THEN 1 ELSE 0 END,
    allow_guests=CASE WHEN category IN ('SELF','PT_ONLY') THEN 0 ELSE allow_guests END
WHERE category IS NOT NULL AND (allow_sauna<>CASE WHEN category IN ('SILVER','GOLD','DIAMOND') THEN 1 ELSE 0 END
    OR (category IN ('SELF','PT_ONLY') AND allow_guests=1));
