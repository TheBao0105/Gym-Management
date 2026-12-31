SET NOCOUNT ON;
SET QUOTED_IDENTIFIER ON;
SET XACT_ABORT ON;
IF LEFT(DB_NAME(),19) <> 'gym_management_e2e_' OR LEN(DB_NAME()) <> 51 THROW 51000, 'Expected isolated SQL Server database', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.users WHERE email='admin@gympro.example' AND role='ADMIN')
    OR (SELECT COUNT(*) FROM dbo.users) <> 1
    THROW 51001, 'Expected test administrator', 1;

-- Read only the public catalogue. Never copy accounts, tokens, receipts or member records from the main DB.
IF EXISTS (
    SELECT version, checksum FROM gym_management.dbo.flyway_schema_history WHERE success = 1
    EXCEPT SELECT version COLLATE Vietnamese_CI_AS, checksum FROM dbo.flyway_schema_history WHERE success = 1
) OR EXISTS (
    SELECT version COLLATE Vietnamese_CI_AS, checksum FROM dbo.flyway_schema_history WHERE success = 1
    EXCEPT SELECT version, checksum FROM gym_management.dbo.flyway_schema_history WHERE success = 1
) THROW 51002, 'Flyway schema differs from the main database', 1;

IF EXISTS (SELECT 1 FROM dbo.members)
    THROW 51003, 'Refusing to seed a non-empty database', 1;

BEGIN TRANSACTION;
UPDATE dest SET name = src.name, price = src.price, duration_days = src.duration_days,
    duration_months = src.duration_months, category = src.category, pt_sessions_included = src.pt_sessions_included
FROM dbo.gym_packages dest
JOIN gym_management.dbo.gym_packages src ON src.code COLLATE DATABASE_DEFAULT = dest.code
WHERE dest.code IN ('FIT-03M','STD-90D','VIP-90D','PT-05S','SELF-30D') AND src.deleted = 0;
IF @@ROWCOUNT <> 5 THROW 51004, 'Incomplete reference catalogue', 1;

DECLARE @today DATE = CONVERT(DATE, SYSDATETIMEOFFSET() AT TIME ZONE 'SE Asia Standard Time');
DECLARE @tomorrow DATETIME2 = DATEADD(DAY, 1, @today);
DECLARE @users TABLE (alias VARCHAR(20), name NVARCHAR(80), role VARCHAR(12), code VARCHAR(16));
INSERT INTO @users VALUES
('staff',N'Lễ tân GymPro','EMPLOYEE','DEMO-STAFF'),
('trainer',N'Đặng Diệu Hương','TRAINER','PT-03'),
('member01',N'Nguyễn Minh Anh','MEMBER','DEMO-01'),
('member02',N'Hội viên lớp Yoga','MEMBER','DEMO-02'),
('member06',N'Hội viên điểm danh','MEMBER','DEMO-06'),
('member13',N'Phan Gia Bảo','MEMBER','DEMO-13'),
('member19',N'Hội viên hết hạn','MEMBER','DEMO-19');

INSERT INTO dbo.users (email, password_hash, full_name, role)
SELECT alias+'@gympro.example', a.password_hash, u.name, u.role
FROM @users u CROSS JOIN dbo.users a WHERE a.email='admin@gympro.example';
INSERT INTO dbo.members (user_id,member_code,checkin_token)
SELECT u.id,p.code,NEWID() FROM dbo.users u JOIN @users p ON u.email=p.alias+'@gympro.example' WHERE p.role='MEMBER';
INSERT INTO dbo.employees(user_id,employee_code)
SELECT id,'DEMO-STAFF' FROM dbo.users WHERE email='staff@gympro.example';
UPDATE dbo.trainers SET user_id=(SELECT id FROM dbo.users WHERE email='trainer@gympro.example'),session_rate=120000
WHERE code='PT-03';

INSERT INTO dbo.memberships(member_id,package_id,package_name,duration_months,duration_days,price_at_purchase,
    start_date,end_date,status,activated_at,access_category,pt_sessions_included)
SELECT m.id, p.id, p.name, p.duration_months, p.duration_days, p.price,
    DATEADD(DAY,-p.duration_days+1,x.last_day), x.last_day, IIF(x.last_day<@today,'EXPIRED','ACTIVE'),
    -- The member has a historical contract with exactly one PT credit for last-credit and refund cases.
    DATEADD(DAY,-p.duration_days+1,x.last_day), p.category, IIF(m.member_code='DEMO-01',1,p.pt_sessions_included)
FROM dbo.members m CROSS JOIN dbo.gym_packages p
CROSS APPLY(SELECT DATEADD(DAY,IIF(m.member_code='DEMO-19',-1,80),@today)) x(last_day)
WHERE p.code='VIP-90D';

-- Simulated, verified receipts exist only inside this disposable database.
INSERT INTO dbo.payments (payment_code,membership_id,member_id,package_id,amount,received_amount,method,provider,
    provider_transaction_id,status,paid_at)
SELECT CONCAT('GYMTEST',id),id,member_id,package_id,price_at_purchase,price_at_purchase,'MB_BANK','SEPAY',
    CONCAT('TEST-',id),'SUCCESS',activated_at FROM dbo.memberships;
INSERT INTO dbo.payment_webhook_logs (payment_id,provider,provider_transaction_id,authenticated,result,payload)
SELECT id,provider,provider_transaction_id,1,'PROCESSED','{}' FROM dbo.payments;

DECLARE @room BIGINT=(SELECT id FROM dbo.rooms WHERE code='R-STUDIO1');
DECLARE @coach BIGINT=(SELECT id FROM dbo.trainers WHERE code='PT-03');
INSERT INTO dbo.schedules (title,category,room_id,trainer_id,start_time,end_time,capacity,booked_count,personal_training)
SELECT title,N'Group-X',@room,@coach,DATEADD(HOUR,h,@tomorrow),DATEADD(HOUR,h+1,@tomorrow),cap,booked,pt
FROM (VALUES (N'Yoga buổi sáng',8,2,1,0),(N'Yoga lớp đầy',10,1,1,0),(N'PT thực hành 1-1',14,1,0,1)) c(title,h,cap,booked,pt);
INSERT INTO dbo.bookings(booking_code,member_id,schedule_id,group_membership_id)
SELECT CONCAT('BK-E2E-',s.id),m.id,s.id,ms.id FROM dbo.members m JOIN dbo.memberships ms ON ms.member_id=m.id
CROSS JOIN dbo.schedules s WHERE m.member_code='DEMO-02' AND s.personal_training=0;
INSERT INTO dbo.check_ins(member_id,membership_id,check_in_time,check_out_time,method,status)
SELECT m.id,ms.id,DATEADD(HOUR,-40,@tomorrow),DATEADD(HOUR,-39,@tomorrow),'QR','CHECKED_OUT'
FROM dbo.members m JOIN dbo.memberships ms ON ms.member_id=m.id WHERE m.member_code='DEMO-01';
COMMIT;
