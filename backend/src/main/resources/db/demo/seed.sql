-- Runs only on the local demo database, outside Flyway and the payment workflow.
IF DB_NAME() <> 'gym_management_demo' THROW 51000, 'Wrong database for demo fixtures', 1;
DECLARE @staff nvarchar(100) = ?, @member nvarchar(100) = ?;
DECLARE @today date = CAST(SYSDATETIMEOFFSET() AT TIME ZONE 'SE Asia Standard Time' AS date);

IF NOT EXISTS (SELECT 1 FROM users WHERE email = 'staff@gympro.example')
BEGIN
    INSERT INTO users(email, password_hash, full_name, role)
    VALUES ('staff@gympro.example', @staff, N'Phạm Thu Hà', 'EMPLOYEE');
    INSERT INTO employees(user_id, employee_code, position, shift, hire_date)
    VALUES (SCOPE_IDENTITY(), 'DEMO-STAFF', N'Lễ tân', 'FULL_TIME', DATEADD(month, -6, @today));
END;

DECLARE @people TABLE (n int PRIMARY KEY, full_name nvarchar(100));
INSERT INTO @people VALUES
    (1,N'Nguyễn Minh Anh'), (2,N'Lê Quốc Bảo'), (3,N'Vũ Hoàng Long'), (4,N'Hoàng Thanh Mai'),
    (5,N'Đỗ Tuấn Kiệt'), (6,N'Trần Bảo Ngọc'), (7,N'Võ Quang Huy'), (8,N'Lý Minh Châu'),
    (9,N'Lê Thanh Sơn'), (10,N'Bùi Thu Thảo'), (11,N'Nguyễn Gia Hân'), (12,N'Đặng Minh Đức'),
    (13,N'Phan Gia Bảo'), (14,N'Vũ Nhật Nam'), (15,N'Phạm Quỳnh Như'), (16,N'Trịnh Khánh Linh'),
    (17,N'Trần Hữu Đạt'), (18,N'Ngô Đức Anh'), (19,N'Đỗ Hà My'), (20,N'Phạm Duy Khang');

DECLARE @n int = 1, @uid bigint, @mid bigint, @ms bigint, @start date, @num varchar(2);
WHILE @n <= 20
BEGIN
    SET @num = RIGHT(CONCAT('0', @n), 2);
    IF NOT EXISTS (SELECT 1 FROM users WHERE email = CONCAT('member', @num, '@gympro.example'))
    BEGIN
        SET @start = DATEADD(day, -CASE WHEN @n <= 16 THEN @n * 4 ELSE 105 + (@n - 17) * 27 END, @today);
        INSERT INTO users(email, password_hash, full_name, role, created_at)
        SELECT CONCAT('member', @num, '@gympro.example'), @member, full_name, 'MEMBER', @start
        FROM @people WHERE n = @n;
        SET @uid = SCOPE_IDENTITY();
        INSERT INTO members(user_id, member_code, checkin_token, join_date, created_at)
        VALUES (@uid, CONCAT('DEMO-', @num), CONVERT(varchar(36), NEWID()), @start, @start);
        SET @mid = SCOPE_IDENTITY();
        INSERT INTO memberships(member_id, package_id, package_name, duration_months, duration_days,
                                price_at_purchase, start_date, end_date, status, activated_at, created_at)
        SELECT @mid, id, name, duration_months, duration_days, price, @start,
               DATEADD(day, duration_days - 1, @start),
               CASE WHEN DATEADD(day, duration_days, @start) > @today THEN 'ACTIVE' ELSE 'EXPIRED' END,
               @start, @start
        FROM gym_packages WHERE code = 'FIT-03M';
        IF @@ROWCOUNT <> 1 THROW 51001, 'Missing demo package FIT-03M', 1;
        SET @ms = SCOPE_IDENTITY();
        INSERT INTO payments(payment_code, membership_id, member_id, package_id, amount, received_amount,
                             method, status, provider, paid_at, created_at, notes)
        SELECT CONCAT('DEMO-', @num), id, member_id, package_id, price_at_purchase, price_at_purchase,
               'MB_BANK', 'SUCCESS', 'DEMO', @start, @start, N'Dữ liệu minh họa, không có chuyển khoản thật'
        FROM memberships WHERE id = @ms;
        INSERT INTO check_ins(member_id, membership_id, check_in_time, check_out_time, method, status, created_at)
        SELECT @mid, @ms, visit, DATEADD(minute, 65, visit), 'QR', 'CHECKED_OUT', visit
        FROM (VALUES (1),(2),(3),(4),(5),(6),(7)) d(days_ago)
        CROSS APPLY (VALUES (DATEADD(day, -d.days_ago,
            DATEADD(hour, 7 + @n % 10, CAST(@today AS datetime2))))) v(visit)
        WHERE visit >= @start AND visit < DATEADD(day, 90, @start);
    END;
    SET @n += 1;
END;

-- Only add vacant room/trainer slots. Reopening the demo never resets existing bookings.
DECLARE @added TABLE (id bigint, capacity int);
INSERT INTO schedules(title, category, intensity, room_id, trainer_id, start_time, end_time, capacity, booked_count)
OUTPUT inserted.id, inserted.capacity INTO @added
SELECT c.title, c.category, c.intensity, r.id, t.id, slot, DATEADD(hour, 1, slot), c.capacity, 0
FROM (VALUES (0),(1),(2),(3),(4),(5),(6)) d(day_no)
CROSS JOIN (VALUES (8, N'Yoga buổi sáng', 'YOGA', 'LOW', 'R-STUDIO1', 'PT-03', 12),
                   (18, N'Boxing căn bản', 'BOXING', 'HIGH', 'R-BOXING', 'PT-02', 4))
    c(hour_no, title, category, intensity, room, trainer, capacity)
JOIN rooms r ON r.code = c.room AND r.status = 'ACTIVE' AND r.deleted = 0
JOIN trainers t ON t.code = c.trainer AND t.status = 'ACTIVE' AND t.deleted = 0
CROSS APPLY (VALUES (DATEADD(hour, c.hour_no, DATEADD(day, d.day_no, CAST(@today AS datetime2))))) v(slot)
WHERE slot > CAST(SYSDATETIMEOFFSET() AT TIME ZONE 'SE Asia Standard Time' AS datetime2)
  AND NOT EXISTS (SELECT 1 FROM schedules s WHERE (s.trainer_id = t.id OR s.room_id = r.id)
                  AND s.start_time < DATEADD(hour, 1, slot) AND s.end_time > slot);

INSERT INTO bookings(booking_code, member_id, schedule_id)
SELECT CONCAT('DEMO-', a.id, '-', m.id), m.id, a.id
FROM @added a JOIN schedules s ON s.id = a.id
JOIN members m ON m.member_code IN ('DEMO-02', 'DEMO-03', 'DEMO-04', 'DEMO-05')
WHERE (a.capacity = 4 OR m.member_code = 'DEMO-02')
  AND EXISTS (SELECT 1 FROM memberships ms WHERE ms.member_id = m.id AND ms.status = 'ACTIVE'
              AND CAST(s.start_time AS date) BETWEEN ms.start_date AND ms.end_date);
UPDATE s SET booked_count = (SELECT COUNT(*) FROM bookings b WHERE b.schedule_id = s.id)
FROM schedules s JOIN @added a ON s.id = a.id;
