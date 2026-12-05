/* =====================================================================
   Gym Management System - Consolidated SQL Server Script (V1..V6)
   Luu y: Runtime su dung Flyway (backend/src/main/resources/db/migration).
   File nay dung de tham khao / khoi tao thu cong tren SQL Server.
   ===================================================================== */

IF DB_ID('gym_management') IS NULL
    CREATE DATABASE gym_management COLLATE Vietnamese_CI_AS;
GO
USE gym_management;
GO

/* =====================================================================
   Gym Management System - V1 Initial schema (Microsoft SQL Server)
   - Má»™t cÆ¡ sá»Ÿ Gym duy nháº¥t (khÃ´ng Ä‘a chi nhÃ¡nh)
   - Chuá»—i vÄƒn báº£n dÃ¹ng NVARCHAR Ä‘á»ƒ há»— trá»£ tiáº¿ng Viá»‡t
   - Enum lÆ°u dáº¡ng chuá»—i + CHECK constraint
   - Soft delete (cá»™t deleted) cho dá»¯ liá»‡u danh má»¥c cáº§n giá»¯ lá»‹ch sá»­
   - Dá»¯ liá»‡u giao dá»‹ch (payments, bookings, check_ins) KHÃ”NG xÃ³a
   ===================================================================== */

/* ---------- USERS ---------- */
CREATE TABLE users (
    id              BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_users PRIMARY KEY,
    email           NVARCHAR(150)  NOT NULL,
    password_hash   NVARCHAR(100)  NOT NULL,
    full_name       NVARCHAR(100)  NOT NULL,
    phone           NVARCHAR(20)   NULL,
    avatar_url      NVARCHAR(500)  NULL,
    role            NVARCHAR(20)   NOT NULL,
    status          NVARCHAR(20)   NOT NULL CONSTRAINT df_users_status DEFAULT 'ACTIVE',
    last_login_at   DATETIME2      NULL,
    created_at      DATETIME2      NOT NULL CONSTRAINT df_users_created DEFAULT SYSDATETIME(),
    updated_at      DATETIME2      NOT NULL CONSTRAINT df_users_updated DEFAULT SYSDATETIME(),
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_role   CHECK (role IN ('ADMIN', 'EMPLOYEE', 'MEMBER')),
    CONSTRAINT ck_users_status CHECK (status IN ('ACTIVE', 'LOCKED'))
);
CREATE UNIQUE INDEX ux_users_phone ON users(phone) WHERE phone IS NOT NULL;
CREATE INDEX ix_users_role_status ON users(role, status);

/* ---------- REFRESH TOKENS (thu há»“i Ä‘Æ°á»£c) ---------- */
CREATE TABLE refresh_tokens (
    id              BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_refresh_tokens PRIMARY KEY,
    user_id         BIGINT         NOT NULL,
    token_hash      NVARCHAR(64)   NOT NULL,   -- SHA-256 hex, khÃ´ng lÆ°u token gá»‘c
    expires_at      DATETIME2      NOT NULL,
    revoked_at      DATETIME2      NULL,
    created_at      DATETIME2      NOT NULL CONSTRAINT df_refresh_created DEFAULT SYSDATETIME(),
    CONSTRAINT uq_refresh_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_user FOREIGN KEY (user_id) REFERENCES users(id)
);
CREATE INDEX ix_refresh_user ON refresh_tokens(user_id);

/* ---------- EMPLOYEES (1-1 USERS) ---------- */
CREATE TABLE employees (
    id              BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_employees PRIMARY KEY,
    user_id         BIGINT         NOT NULL,
    employee_code   NVARCHAR(20)   NOT NULL,
    position        NVARCHAR(100)  NULL,
    shift           NVARCHAR(20)   NULL,
    salary          NUMERIC(15,2)  NULL,
    hire_date       DATE           NULL,
    status          NVARCHAR(20)   NOT NULL CONSTRAINT df_employees_status DEFAULT 'ACTIVE',
    notes           NVARCHAR(1000) NULL,
    created_at      DATETIME2      NOT NULL CONSTRAINT df_employees_created DEFAULT SYSDATETIME(),
    updated_at      DATETIME2      NOT NULL CONSTRAINT df_employees_updated DEFAULT SYSDATETIME(),
    CONSTRAINT uq_employees_user UNIQUE (user_id),
    CONSTRAINT uq_employees_code UNIQUE (employee_code),
    CONSTRAINT fk_employees_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT ck_employees_shift  CHECK (shift IS NULL OR shift IN ('MORNING', 'AFTERNOON', 'EVENING', 'FULL_TIME')),
    CONSTRAINT ck_employees_status CHECK (status IN ('ACTIVE', 'ON_LEAVE', 'TERMINATED')),
    CONSTRAINT ck_employees_salary CHECK (salary IS NULL OR salary >= 0)
);

/* ---------- MEMBERS (1-1 USERS) ---------- */
CREATE TABLE members (
    id                      BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_members PRIMARY KEY,
    user_id                 BIGINT         NOT NULL,
    member_code             NVARCHAR(20)   NOT NULL,
    gender                  NVARCHAR(10)   NULL,
    date_of_birth           DATE           NULL,
    address                 NVARCHAR(255)  NULL,
    emergency_contact_name  NVARCHAR(100)  NULL,
    emergency_contact_phone NVARCHAR(20)   NULL,
    height_cm               NUMERIC(5,1)   NULL,
    weight_kg               NUMERIC(5,1)   NULL,
    notes                   NVARCHAR(1000) NULL,
    checkin_token           NVARCHAR(64)   NOT NULL,  -- token ngáº«u nhiÃªn cho QR Check-in
    checkin_token_rotated_at DATETIME2     NULL,
    deleted                 BIT            NOT NULL CONSTRAINT df_members_deleted DEFAULT 0,
    created_at              DATETIME2      NOT NULL CONSTRAINT df_members_created DEFAULT SYSDATETIME(),
    updated_at              DATETIME2      NOT NULL CONSTRAINT df_members_updated DEFAULT SYSDATETIME(),
    CONSTRAINT uq_members_user UNIQUE (user_id),
    CONSTRAINT uq_members_code UNIQUE (member_code),
    CONSTRAINT uq_members_checkin_token UNIQUE (checkin_token),
    CONSTRAINT fk_members_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT ck_members_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER'))
);

/* ---------- GYM PACKAGES (máº«u gÃ³i táº­p) ---------- */
CREATE TABLE gym_packages (
    id                   BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_gym_packages PRIMARY KEY,
    code                 NVARCHAR(30)   NOT NULL,
    name                 NVARCHAR(150)  NOT NULL,
    description          NVARCHAR(1000) NULL,
    benefits             NVARCHAR(MAX)  NULL,      -- má»—i quyá»n lá»£i má»™t dÃ²ng
    price                NUMERIC(15,2)  NOT NULL,
    original_price       NUMERIC(15,2)  NULL,
    duration_months      INT            NOT NULL,
    category             NVARCHAR(20)   NULL,
    pt_sessions_included INT            NOT NULL CONSTRAINT df_packages_pt DEFAULT 0,
    allow_sauna          BIT            NOT NULL CONSTRAINT df_packages_sauna DEFAULT 0,
    allow_guests         BIT            NOT NULL CONSTRAINT df_packages_guests DEFAULT 0,
    is_popular           BIT            NOT NULL CONSTRAINT df_packages_popular DEFAULT 0,
    status               NVARCHAR(20)   NOT NULL CONSTRAINT df_packages_status DEFAULT 'ACTIVE',
    deleted              BIT            NOT NULL CONSTRAINT df_packages_deleted DEFAULT 0,
    created_at           DATETIME2      NOT NULL CONSTRAINT df_packages_created DEFAULT SYSDATETIME(),
    updated_at           DATETIME2      NOT NULL CONSTRAINT df_packages_updated DEFAULT SYSDATETIME(),
    CONSTRAINT uq_packages_code UNIQUE (code),
    CONSTRAINT ck_packages_price    CHECK (price > 0),
    CONSTRAINT ck_packages_original CHECK (original_price IS NULL OR original_price >= price),
    CONSTRAINT ck_packages_duration CHECK (duration_months > 0),
    CONSTRAINT ck_packages_pt       CHECK (pt_sessions_included >= 0),
    CONSTRAINT ck_packages_category CHECK (category IS NULL OR category IN ('BASIC', 'SILVER', 'GOLD', 'DIAMOND', 'PT_ONLY')),
    CONSTRAINT ck_packages_status   CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

/* ---------- MEMBERSHIPS (gÃ³i há»™i viÃªn Ä‘Ã£ mua) ---------- */
CREATE TABLE memberships (
    id                  BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_memberships PRIMARY KEY,
    member_id           BIGINT         NOT NULL,
    package_id          BIGINT         NOT NULL,
    package_name        NVARCHAR(150)  NOT NULL,   -- snapshot táº¡i thá»i Ä‘iá»ƒm mua
    duration_months     INT            NOT NULL,   -- snapshot
    price_at_purchase   NUMERIC(15,2)  NOT NULL,   -- snapshot
    start_date          DATE           NULL,       -- NULL khi cÃ²n PENDING
    end_date            DATE           NULL,
    status              NVARCHAR(20)   NOT NULL CONSTRAINT df_memberships_status DEFAULT 'PENDING',
    renewed_from_id     BIGINT         NULL,
    activated_at        DATETIME2      NULL,
    cancelled_at        DATETIME2      NULL,
    cancel_reason       NVARCHAR(500)  NULL,
    created_by_user_id  BIGINT         NULL,
    notes               NVARCHAR(1000) NULL,
    created_at          DATETIME2      NOT NULL CONSTRAINT df_memberships_created DEFAULT SYSDATETIME(),
    updated_at          DATETIME2      NOT NULL CONSTRAINT df_memberships_updated DEFAULT SYSDATETIME(),
    CONSTRAINT fk_memberships_member  FOREIGN KEY (member_id)  REFERENCES members(id),
    CONSTRAINT fk_memberships_package FOREIGN KEY (package_id) REFERENCES gym_packages(id),
    CONSTRAINT fk_memberships_renewed FOREIGN KEY (renewed_from_id) REFERENCES memberships(id),
    CONSTRAINT fk_memberships_creator FOREIGN KEY (created_by_user_id) REFERENCES users(id),
    CONSTRAINT ck_memberships_status CHECK (status IN ('PENDING', 'ACTIVE', 'EXPIRED', 'CANCELLED')),
    CONSTRAINT ck_memberships_price  CHECK (price_at_purchase >= 0),
    CONSTRAINT ck_memberships_dates  CHECK (end_date IS NULL OR start_date IS NULL OR end_date >= start_date)
);
CREATE INDEX ix_memberships_member_status ON memberships(member_id, status);
CREATE INDEX ix_memberships_status_end ON memberships(status, end_date);

/* ---------- ROOMS ---------- */
CREATE TABLE rooms (
    id                   BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_rooms PRIMARY KEY,
    code                 NVARCHAR(30)   NOT NULL,
    name                 NVARCHAR(150)  NOT NULL,
    room_type            NVARCHAR(30)   NULL,
    description          NVARCHAR(1000) NULL,
    capacity             INT            NOT NULL,
    equipment_count      INT            NULL,
    equipment_highlights NVARCHAR(MAX)  NULL,      -- má»—i thiáº¿t bá»‹ má»™t dÃ²ng
    status               NVARCHAR(20)   NOT NULL CONSTRAINT df_rooms_status DEFAULT 'ACTIVE',
    deleted              BIT            NOT NULL CONSTRAINT df_rooms_deleted DEFAULT 0,
    created_at           DATETIME2      NOT NULL CONSTRAINT df_rooms_created DEFAULT SYSDATETIME(),
    updated_at           DATETIME2      NOT NULL CONSTRAINT df_rooms_updated DEFAULT SYSDATETIME(),
    CONSTRAINT uq_rooms_code UNIQUE (code),
    CONSTRAINT ck_rooms_capacity CHECK (capacity > 0),
    CONSTRAINT ck_rooms_type   CHECK (room_type IS NULL OR room_type IN ('GYM_FLOOR', 'YOGA', 'BOXING', 'CYCLING', 'SAUNA', 'PT_VIP', 'OTHER')),
    CONSTRAINT ck_rooms_status CHECK (status IN ('ACTIVE', 'MAINTENANCE', 'INACTIVE'))
);
CREATE UNIQUE INDEX ux_rooms_name_active ON rooms(name) WHERE deleted = 0;

/* ---------- TRAINERS ---------- */
CREATE TABLE trainers (
    id                BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_trainers PRIMARY KEY,
    code              NVARCHAR(20)   NOT NULL,
    full_name         NVARCHAR(100)  NOT NULL,
    nickname          NVARCHAR(100)  NULL,
    phone             NVARCHAR(20)   NULL,
    email             NVARCHAR(150)  NULL,
    specialties       NVARCHAR(1000) NULL,     -- má»—i chuyÃªn mÃ´n má»™t dÃ²ng
    certifications    NVARCHAR(2000) NULL,     -- má»—i chá»©ng chá»‰ má»™t dÃ²ng
    bio               NVARCHAR(2000) NULL,
    experience_years  INT            NULL,
    hourly_rate       NUMERIC(15,2)  NULL,
    avatar_url        NVARCHAR(500)  NULL,
    status            NVARCHAR(20)   NOT NULL CONSTRAINT df_trainers_status DEFAULT 'ACTIVE',
    deleted           BIT            NOT NULL CONSTRAINT df_trainers_deleted DEFAULT 0,
    created_at        DATETIME2      NOT NULL CONSTRAINT df_trainers_created DEFAULT SYSDATETIME(),
    updated_at        DATETIME2      NOT NULL CONSTRAINT df_trainers_updated DEFAULT SYSDATETIME(),
    CONSTRAINT uq_trainers_code UNIQUE (code),
    CONSTRAINT ck_trainers_status CHECK (status IN ('ACTIVE', 'ON_LEAVE', 'INACTIVE')),
    CONSTRAINT ck_trainers_exp    CHECK (experience_years IS NULL OR experience_years >= 0)
);
CREATE UNIQUE INDEX ux_trainers_email ON trainers(email) WHERE email IS NOT NULL AND deleted = 0;
CREATE UNIQUE INDEX ux_trainers_phone ON trainers(phone) WHERE phone IS NOT NULL AND deleted = 0;

/* ---------- SCHEDULES ---------- */
CREATE TABLE schedules (
    id                 BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_schedules PRIMARY KEY,
    title              NVARCHAR(150)  NOT NULL,
    category           NVARCHAR(30)   NULL,
    intensity          NVARCHAR(20)   NULL,
    description        NVARCHAR(1000) NULL,
    room_id            BIGINT         NOT NULL,
    trainer_id         BIGINT         NULL,
    start_time         DATETIME2      NOT NULL,
    end_time           DATETIME2      NOT NULL,
    capacity           INT            NOT NULL,
    booked_count       INT            NOT NULL CONSTRAINT df_schedules_booked DEFAULT 0,
    status             NVARCHAR(20)   NOT NULL CONSTRAINT df_schedules_status DEFAULT 'SCHEDULED',
    cancel_reason      NVARCHAR(500)  NULL,
    created_by_user_id BIGINT         NULL,
    created_at         DATETIME2      NOT NULL CONSTRAINT df_schedules_created DEFAULT SYSDATETIME(),
    updated_at         DATETIME2      NOT NULL CONSTRAINT df_schedules_updated DEFAULT SYSDATETIME(),
    CONSTRAINT fk_schedules_room    FOREIGN KEY (room_id)    REFERENCES rooms(id),
    CONSTRAINT fk_schedules_trainer FOREIGN KEY (trainer_id) REFERENCES trainers(id),
    CONSTRAINT fk_schedules_creator FOREIGN KEY (created_by_user_id) REFERENCES users(id),
    CONSTRAINT ck_schedules_time     CHECK (end_time > start_time),
    CONSTRAINT ck_schedules_capacity CHECK (capacity > 0),
    -- Chá»‘t cháº·n cuá»‘i cÃ¹ng á»Ÿ táº§ng DB: khÃ´ng bao giá» vÆ°á»£t sá»©c chá»©a
    CONSTRAINT ck_schedules_booked   CHECK (booked_count >= 0 AND booked_count <= capacity),
    CONSTRAINT ck_schedules_status   CHECK (status IN ('SCHEDULED', 'CANCELLED', 'COMPLETED')),
    CONSTRAINT ck_schedules_intensity CHECK (intensity IS NULL OR intensity IN ('LOW', 'MEDIUM', 'HIGH', 'EXTREME'))
);
CREATE INDEX ix_schedules_start ON schedules(start_time);
CREATE INDEX ix_schedules_room_time ON schedules(room_id, start_time, end_time);
CREATE INDEX ix_schedules_trainer_time ON schedules(trainer_id, start_time, end_time);

/* ---------- BOOKINGS ---------- */
CREATE TABLE bookings (
    id                 BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_bookings PRIMARY KEY,
    booking_code       NVARCHAR(30)   NOT NULL,
    member_id          BIGINT         NOT NULL,
    schedule_id        BIGINT         NOT NULL,
    status             NVARCHAR(20)   NOT NULL CONSTRAINT df_bookings_status DEFAULT 'BOOKED',
    notes              NVARCHAR(500)  NULL,
    cancelled_at       DATETIME2      NULL,
    cancel_reason      NVARCHAR(500)  NULL,
    created_by_user_id BIGINT         NULL,
    created_at         DATETIME2      NOT NULL CONSTRAINT df_bookings_created DEFAULT SYSDATETIME(),
    updated_at         DATETIME2      NOT NULL CONSTRAINT df_bookings_updated DEFAULT SYSDATETIME(),
    CONSTRAINT uq_bookings_code UNIQUE (booking_code),
    CONSTRAINT fk_bookings_member   FOREIGN KEY (member_id)   REFERENCES members(id),
    CONSTRAINT fk_bookings_schedule FOREIGN KEY (schedule_id) REFERENCES schedules(id),
    CONSTRAINT fk_bookings_creator  FOREIGN KEY (created_by_user_id) REFERENCES users(id),
    CONSTRAINT ck_bookings_status CHECK (status IN ('BOOKED', 'CANCELLED', 'COMPLETED', 'NO_SHOW'))
);
-- Má»™t há»™i viÃªn chá»‰ cÃ³ 1 booking cÃ²n hiá»‡u lá»±c cho má»—i lá»‹ch (cho phÃ©p Ä‘áº·t láº¡i sau khi há»§y)
CREATE UNIQUE INDEX ux_bookings_member_schedule_active
    ON bookings(member_id, schedule_id) WHERE status IN ('BOOKED', 'COMPLETED', 'NO_SHOW');
CREATE INDEX ix_bookings_schedule_status ON bookings(schedule_id, status);
CREATE INDEX ix_bookings_member_created ON bookings(member_id, created_at);

/* ---------- PAYMENTS ---------- */
CREATE TABLE payments (
    id                      BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_payments PRIMARY KEY,
    payment_code            NVARCHAR(40)   NOT NULL,  -- mÃ£ giao dá»‹ch ná»™i bá»™, náº±m trong ná»™i dung CK
    membership_id           BIGINT         NOT NULL,
    member_id               BIGINT         NOT NULL,
    amount                  NUMERIC(15,2)  NOT NULL,
    method                  NVARCHAR(20)   NOT NULL,
    status                  NVARCHAR(20)   NOT NULL CONSTRAINT df_payments_status DEFAULT 'PENDING',
    transfer_content        NVARCHAR(255)  NULL,
    bank_account_no         NVARCHAR(30)   NULL,
    expires_at              DATETIME2      NULL,
    paid_at                 DATETIME2      NULL,
    provider                NVARCHAR(30)   NULL,
    provider_transaction_id NVARCHAR(100)  NULL,
    received_amount         NUMERIC(15,2)  NULL,
    refund_amount           NUMERIC(15,2)  NULL,
    refunded_at             DATETIME2      NULL,
    refund_reason           NVARCHAR(500)  NULL,
    failure_reason          NVARCHAR(500)  NULL,
    confirmed_by_user_id    BIGINT         NULL,      -- nhÃ¢n viÃªn xÃ¡c nháº­n tiá»n máº·t
    notes                   NVARCHAR(1000) NULL,
    created_at              DATETIME2      NOT NULL CONSTRAINT df_payments_created DEFAULT SYSDATETIME(),
    updated_at              DATETIME2      NOT NULL CONSTRAINT df_payments_updated DEFAULT SYSDATETIME(),
    CONSTRAINT uq_payments_code UNIQUE (payment_code),
    CONSTRAINT fk_payments_membership FOREIGN KEY (membership_id) REFERENCES memberships(id),
    CONSTRAINT fk_payments_member     FOREIGN KEY (member_id)     REFERENCES members(id),
    CONSTRAINT fk_payments_confirmer  FOREIGN KEY (confirmed_by_user_id) REFERENCES users(id),
    CONSTRAINT ck_payments_amount CHECK (amount > 0),
    CONSTRAINT ck_payments_method CHECK (method IN ('CASH', 'BANK_TRANSFER', 'VIETQR')),
    CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'EXPIRED', 'REFUNDED')),
    CONSTRAINT ck_payments_refund CHECK (refund_amount IS NULL OR (refund_amount > 0 AND refund_amount <= amount))
);
-- Idempotency: má»™t giao dá»‹ch ngÃ¢n hÃ ng chá»‰ gáº¯n vá»›i má»™t payment
CREATE UNIQUE INDEX ux_payments_provider_tx
    ON payments(provider, provider_transaction_id) WHERE provider_transaction_id IS NOT NULL;
-- Má»™t membership khÃ´ng thá»ƒ cÃ³ 2 payment Ä‘ang chá»/thÃ nh cÃ´ng cÃ¹ng lÃºc
CREATE UNIQUE INDEX ux_payments_membership_open
    ON payments(membership_id) WHERE status IN ('PENDING', 'SUCCESS');
CREATE INDEX ix_payments_member_created ON payments(member_id, created_at);
CREATE INDEX ix_payments_status_expires ON payments(status, expires_at);
CREATE INDEX ix_payments_paid_at ON payments(paid_at);

/* ---------- PAYMENT WEBHOOK LOGS (nháº­t kÃ½ má»i webhook nháº­n Ä‘Æ°á»£c) ---------- */
CREATE TABLE payment_webhook_logs (
    id                      BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_payment_webhook_logs PRIMARY KEY,
    provider                NVARCHAR(30)   NOT NULL,
    provider_transaction_id NVARCHAR(100)  NULL,
    payload                 NVARCHAR(MAX)  NOT NULL,
    authenticated           BIT            NOT NULL,
    result                  NVARCHAR(30)   NOT NULL,
    message                 NVARCHAR(500)  NULL,
    payment_id              BIGINT         NULL,
    received_at             DATETIME2      NOT NULL CONSTRAINT df_webhook_received DEFAULT SYSDATETIME(),
    CONSTRAINT fk_webhook_payment FOREIGN KEY (payment_id) REFERENCES payments(id),
    CONSTRAINT ck_webhook_result CHECK (result IN ('PROCESSED', 'DUPLICATE', 'IGNORED', 'UNAUTHORIZED',
                                                   'PAYMENT_NOT_FOUND', 'AMOUNT_MISMATCH', 'ACCOUNT_MISMATCH',
                                                   'INVALID_STATE', 'ERROR'))
);
CREATE INDEX ix_webhook_provider_tx ON payment_webhook_logs(provider, provider_transaction_id);
CREATE INDEX ix_webhook_received ON payment_webhook_logs(received_at);

/* ---------- CHECK-INS ---------- */
CREATE TABLE check_ins (
    id                   BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_check_ins PRIMARY KEY,
    member_id            BIGINT         NOT NULL,
    membership_id        BIGINT         NULL,
    booking_id           BIGINT         NULL,
    check_in_time        DATETIME2      NOT NULL,
    check_out_time       DATETIME2      NULL,
    method               NVARCHAR(20)   NOT NULL,
    status               NVARCHAR(20)   NOT NULL,
    denial_reason        NVARCHAR(500)  NULL,
    processed_by_user_id BIGINT         NULL,
    created_at           DATETIME2      NOT NULL CONSTRAINT df_checkins_created DEFAULT SYSDATETIME(),
    CONSTRAINT fk_checkins_member     FOREIGN KEY (member_id)     REFERENCES members(id),
    CONSTRAINT fk_checkins_membership FOREIGN KEY (membership_id) REFERENCES memberships(id),
    CONSTRAINT fk_checkins_booking    FOREIGN KEY (booking_id)    REFERENCES bookings(id),
    CONSTRAINT fk_checkins_processor  FOREIGN KEY (processed_by_user_id) REFERENCES users(id),
    CONSTRAINT ck_checkins_method CHECK (method IN ('QR', 'MANUAL')),
    CONSTRAINT ck_checkins_status CHECK (status IN ('CHECKED_IN', 'CHECKED_OUT', 'DENIED')),
    CONSTRAINT ck_checkins_time   CHECK (check_out_time IS NULL OR check_out_time >= check_in_time)
);
CREATE INDEX ix_checkins_member_time ON check_ins(member_id, check_in_time);
CREATE INDEX ix_checkins_time ON check_ins(check_in_time);

/* ---------- CHAT MESSAGES (AI Coach) ---------- */
CREATE TABLE chat_messages (
    id          BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_chat_messages PRIMARY KEY,
    user_id     BIGINT         NOT NULL,
    sender      NVARCHAR(10)   NOT NULL,
    content     NVARCHAR(MAX)  NOT NULL,
    created_at  DATETIME2      NOT NULL CONSTRAINT df_chat_created DEFAULT SYSDATETIME(),
    CONSTRAINT fk_chat_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT ck_chat_sender CHECK (sender IN ('USER', 'AI'))
);
CREATE INDEX ix_chat_user_created ON chat_messages(user_id, created_at);

GO
/* =====================================================================
   V3 - Bá»• sung thÃ´ng tin há»“ sÆ¡ cÃ¡ nhÃ¢n cho báº£ng employees
   ===================================================================== */

ALTER TABLE employees
    ADD gender        NVARCHAR(10)  NULL CONSTRAINT ck_employees_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER')),
        date_of_birth DATE          NULL,
        address       NVARCHAR(255) NULL;
GO

CREATE INDEX ix_employees_status ON employees(status);
CREATE INDEX ix_employees_position ON employees(position);
GO

GO
/* =====================================================================
   V4 - Bá»• sung join_date vÃ  status cho báº£ng members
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

GO
/* =====================================================================
   V5 - Bá»• sung duration_days, deleted_at vÃ  unique index tÃªn gÃ³i táº­p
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

GO
/* =====================================================================
   V6 - Bá»• sung duration_days snapshot cho báº£ng memberships
   ===================================================================== */

ALTER TABLE memberships
    ADD duration_days INT NULL CONSTRAINT ck_memberships_duration_days CHECK (duration_days IS NULL OR duration_days > 0);
GO

UPDATE memberships
SET duration_days = duration_months * 30
WHERE duration_days IS NULL;
GO

ALTER TABLE memberships
    ALTER COLUMN duration_days INT NOT NULL;
GO

GO
/* =====================================================================
   V2 - Seed dá»¯ liá»‡u danh má»¥c (gÃ³i táº­p, phÃ²ng táº­p, huáº¥n luyá»‡n viÃªn)
   TÃ i khoáº£n ADMIN KHÃ”NG seed á»Ÿ Ä‘Ã¢y: Ä‘Æ°á»£c táº¡o bá»Ÿi DataInitializer
   tá»« biáº¿n mÃ´i trÆ°á»ng (máº­t kháº©u Ä‘Æ°á»£c mÃ£ hÃ³a BCrypt).
   ===================================================================== */

INSERT INTO gym_packages (code, name, description, benefits, price, original_price, duration_months,
                          category, pt_sessions_included, allow_sauna, allow_guests, is_popular, status)
VALUES
(N'FIT-03M', N'Standard Gym Fit',
 N'GÃ³i táº­p thá»ƒ hÃ¬nh tiÃªu chuáº©n, khÃ´ng giá»›i háº¡n sá»‘ lÆ°á»£t vÃ o sÃ n táº­p gym vÃ  mÃ¡y cardio.',
 N'Táº­p luyá»‡n khÃ´ng giá»›i háº¡n khung giá» (06:00 - 22:00)
Sá»­ dá»¥ng Ä‘áº§y Ä‘á»§ mÃ¡y táº¡ vÃ  mÃ¡y Cardio
Tá»§ Ä‘á»“ cÃ¡ nhÃ¢n
01 buá»•i Ä‘á»‹nh hÆ°á»›ng táº­p luyá»‡n cÃ¹ng HLV',
 2400000, 2800000, 3, N'BASIC', 1, 0, 0, 0, N'ACTIVE'),

(N'SLV-06M', N'VIP Silver Pass',
 N'Táº­n hÆ°á»Ÿng toÃ n diá»‡n khu táº­p táº¡, phÃ²ng xÃ´ng hÆ¡i vÃ  cÃ¡c lá»›p Group X.',
 N'Bao gá»“m toÃ n bá»™ quyá»n lá»£i Standard Gym
Miá»…n phÃ­ xÃ´ng hÆ¡i Sauna & Steambath
Tham gia táº¥t cáº£ cÃ¡c lá»›p Group X (Yoga, Zumba, HIIT)
03 buá»•i táº­p 1-1 cÃ¹ng HLV cÃ¡ nhÃ¢n (PT)
KhÄƒn táº­p vÃ  nÆ°á»›c uá»‘ng miá»…n phÃ­ má»—i ngÃ y',
 4900000, 5800000, 6, N'SILVER', 3, 1, 0, 0, N'ACTIVE'),

(N'GLD-12M', N'VIP Gold Athletics',
 N'GÃ³i táº­p Ä‘Æ°á»£c yÃªu thÃ­ch nháº¥t: Ä‘áº§y Ä‘á»§ tiá»‡n Ã­ch, xÃ´ng hÆ¡i, Ä‘o InBody Ä‘á»‹nh ká»³ vÃ  10 buá»•i PT.',
 N'Táº·ng 10 buá»•i Huáº¥n luyá»‡n viÃªn PT 1-1
XÃ´ng hÆ¡i khÃ´/Æ°á»›t Sauna & Bá»ƒ sá»¥c Jacuzzi
Äo chá»‰ sá»‘ cÆ¡ thá»ƒ InBody hÃ ng thÃ¡ng
ÄÆ°á»£c dáº«n 1 ngÆ°á»i báº¡n Ä‘i cÃ¹ng vÃ o cuá»‘i tuáº§n
KhÄƒn táº¯m vÃ  nÆ°á»›c uá»‘ng khÃ´ng giá»›i háº¡n',
 8900000, 11500000, 12, N'GOLD', 10, 1, 1, 1, N'ACTIVE'),

(N'DIA-24M', N'Diamond Black All-Access',
 N'ToÃ n quyá»n sá»­ dá»¥ng má»i tiá»‡n Ã­ch, 25 buá»•i PT vÃ  tÆ° váº¥n dinh dÆ°á»¡ng riÃªng.',
 N'ToÃ n quyá»n sá»­ dá»¥ng má»i khu vá»±c trong 24 thÃ¡ng
Táº·ng 25 buá»•i PT cÃ¡ nhÃ¢n kÃ¨m giÃ¡o Ã¡n dinh dÆ°á»¡ng
Tá»§ Ä‘á»“ riÃªng vÃ  Ä‘á»— xe miá»…n phÃ­
PhÃ²ng táº¯m VIP riÃªng
Bá»™ quÃ  táº·ng: TÃºi thá»ƒ thao, BÃ¬nh giá»¯ nhiá»‡t',
 15900000, 21000000, 24, N'DIAMOND', 25, 1, 1, 0, N'ACTIVE'),

(N'PT-30S', N'GÃ³i PT ChuyÃªn Biá»‡t (30 Buá»•i)',
 N'Huáº¥n luyá»‡n viÃªn cÃ¡ nhÃ¢n 1-1 chuyÃªn sÃ¢u: tÄƒng cÆ¡, giáº£m má»¡ theo má»¥c tiÃªu.',
 N'30 buá»•i táº­p 1-1 cÃ¹ng HLV cÃ³ chá»©ng chá»‰ quá»‘c táº¿
GiÃ¡o Ã¡n thiáº¿t káº¿ riÃªng theo thá»ƒ tráº¡ng
Thá»±c Ä‘Æ¡n dinh dÆ°á»¡ng tham kháº£o hÃ ng ngÃ y',
 12000000, 15000000, 3, N'PT_ONLY', 30, 1, 0, 0, N'ACTIVE');

INSERT INTO rooms (code, name, room_type, description, capacity, equipment_count, equipment_highlights, status)
VALUES
(N'R-FREEWEIGHT', N'SÃ n Táº¡ Free-Weights & MÃ¡y Selectorized', N'GYM_FLOOR',
 N'Khu vá»±c táº­p táº¡ náº·ng, gháº¿ Bench Press, Dumbbell 2kg - 60kg, Power Rack & Deadlift Platform.',
 90, 65, N'Power Rack x4
Dumbbell & Barbell
Leg Press 45 Ä‘á»™
Smith Machine x2', N'ACTIVE'),

(N'R-CARDIO', N'Khu Vá»±c Cardio', N'GYM_FLOOR',
 N'MÃ¡y cháº¡y bá»™, mÃ¡y leo cáº§u thang, xe Ä‘áº¡p giÃ³ vÃ  mÃ¡y chÃ¨o thuyá»n.',
 50, 38, N'MÃ¡y cháº¡y bá»™ x16
MÃ¡y leo cáº§u thang x6
MÃ¡y chÃ¨o thuyá»n x4
Xe Ä‘áº¡p giÃ³ x4', N'ACTIVE'),

(N'R-STUDIO1', N'Studio Group-X & Yoga', N'YOGA',
 N'SÃ n gá»— chuyÃªn dá»¥ng tiÃªu Ã¢m, trang bá»‹ tháº£m Yoga, bÃ³ng Pilates vÃ  dÃ¢y khÃ¡ng lá»±c.',
 25, 30, N'Tháº£m Yoga x30
BÃ³ng Swiss Ball
Gáº¡ch Yoga
DÃ¢y khÃ¡ng lá»±c', N'ACTIVE'),

(N'R-BOXING', N'VÃµ ÄÃ i Boxing & Combat', N'BOXING',
 N'SÃ n Ä‘Ã i boxing, bao cÃ¡t háº¡ng náº·ng, gÄƒng tay vÃ  dá»¥ng cá»¥ Ä‘á»¡ Ä‘Ã²n.',
 20, 22, N'VÃµ Ä‘Ã i 5x5m
Bao cÃ¡t x8
BÃ³ng pháº£n xáº¡ x4
GÄƒng tay thi Ä‘áº¥u', N'ACTIVE'),

(N'R-SAUNA', N'Khu Phá»¥c Há»“i Sauna & Jacuzzi', N'SAUNA',
 N'PhÃ²ng xÃ´ng khÃ´, xÃ´ng Æ°á»›t vÃ  bá»ƒ sá»¥c Jacuzzi.',
 18, 8, N'LÃ² xÃ´ng Ä‘Ã¡
Bá»ƒ Jacuzzi
Bá»ƒ ngÃ¢m láº¡nh', N'ACTIVE');

INSERT INTO trainers (code, full_name, nickname, phone, email, specialties, certifications, bio,
                      experience_years, hourly_rate, status)
VALUES
(N'PT-01', N'Nguyá»…n Tuáº¥n Anh', N'Coach Kevin', N'0903344556', N'tuananh.pt@apex.gym',
 N'TÄƒng cÆ¡ Hypertrophy
Thá»ƒ hÃ¬nh Men Physique
Sá»­a dÃ¡ng & Lá»‡ch cÆ¡',
 N'NASM Certified Personal Trainer
NASM Corrective Exercise Specialist',
 N'7 nÄƒm kinh nghiá»‡m huáº¥n luyá»‡n thá»ƒ hÃ¬nh. Chá»©ng chá»‰ quá»‘c táº¿ NASM CPT & CES.',
 7, 450000, N'ACTIVE'),

(N'PT-02', N'Tráº§n Long', N'Coach Dragon', N'0908877665', N'tranlong.boxing@apex.gym',
 N'Kickboxing
MMA Combat
Giáº£m má»¡ HIIT',
 N'Chá»©ng chá»‰ Huáº¥n luyá»‡n Boxing
ACE Certified Personal Trainer',
 N'Cá»±u VÄV Muay ThÃ¡i & Kickboxing. Phong cÃ¡ch huáº¥n luyá»‡n nÄƒng Ä‘á»™ng, táº­p trung Ä‘á»‘t calo vÃ  pháº£n xáº¡.',
 6, 400000, N'ACTIVE'),

(N'PT-03', N'Äáº·ng Diá»‡u HÆ°Æ¡ng', N'Master HÆ°Æ¡ng', N'0919988776', N'dieuhuong.yoga@apex.gym',
 N'Yoga
Pilates
Phá»¥c há»“i chá»©c nÄƒng váº­n Ä‘á»™ng',
 N'Yoga Alliance RYT-500',
 N'Huáº¥n luyá»‡n viÃªn Yoga & Pilates, chÃº trá»ng hÆ¡i thá»Ÿ, sá»± linh hoáº¡t vÃ  phá»¥c há»“i.',
 9, 380000, N'ACTIVE');

