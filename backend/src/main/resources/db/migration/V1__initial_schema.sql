/* =====================================================================
   Gym Management System - V1 Initial schema (Microsoft SQL Server)
   - Một cơ sở Gym duy nhất (không đa chi nhánh)
   - Chuỗi văn bản dùng NVARCHAR để hỗ trợ tiếng Việt
   - Enum lưu dạng chuỗi + CHECK constraint
   - Soft delete (cột deleted) cho dữ liệu danh mục cần giữ lịch sử
   - Dữ liệu giao dịch (payments, bookings, check_ins) KHÔNG xóa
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

/* ---------- REFRESH TOKENS (thu hồi được) ---------- */
CREATE TABLE refresh_tokens (
    id              BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_refresh_tokens PRIMARY KEY,
    user_id         BIGINT         NOT NULL,
    token_hash      NVARCHAR(64)   NOT NULL,   -- SHA-256 hex, không lưu token gốc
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
    checkin_token           NVARCHAR(64)   NOT NULL,  -- token ngẫu nhiên cho QR Check-in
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

/* ---------- GYM PACKAGES (mẫu gói tập) ---------- */
CREATE TABLE gym_packages (
    id                   BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_gym_packages PRIMARY KEY,
    code                 NVARCHAR(30)   NOT NULL,
    name                 NVARCHAR(150)  NOT NULL,
    description          NVARCHAR(1000) NULL,
    benefits             NVARCHAR(MAX)  NULL,      -- mỗi quyền lợi một dòng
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

/* ---------- MEMBERSHIPS (gói hội viên đã mua) ---------- */
CREATE TABLE memberships (
    id                  BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_memberships PRIMARY KEY,
    member_id           BIGINT         NOT NULL,
    package_id          BIGINT         NOT NULL,
    package_name        NVARCHAR(150)  NOT NULL,   -- snapshot tại thời điểm mua
    duration_months     INT            NOT NULL,   -- snapshot
    price_at_purchase   NUMERIC(15,2)  NOT NULL,   -- snapshot
    start_date          DATE           NULL,       -- NULL khi còn PENDING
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
    equipment_highlights NVARCHAR(MAX)  NULL,      -- mỗi thiết bị một dòng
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
    specialties       NVARCHAR(1000) NULL,     -- mỗi chuyên môn một dòng
    certifications    NVARCHAR(2000) NULL,     -- mỗi chứng chỉ một dòng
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
    -- Chốt chặn cuối cùng ở tầng DB: không bao giờ vượt sức chứa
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
-- Một hội viên chỉ có 1 booking còn hiệu lực cho mỗi lịch (cho phép đặt lại sau khi hủy)
CREATE UNIQUE INDEX ux_bookings_member_schedule_active
    ON bookings(member_id, schedule_id) WHERE status IN ('BOOKED', 'COMPLETED', 'NO_SHOW');
CREATE INDEX ix_bookings_schedule_status ON bookings(schedule_id, status);
CREATE INDEX ix_bookings_member_created ON bookings(member_id, created_at);

/* ---------- PAYMENTS ---------- */
CREATE TABLE payments (
    id                      BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT pk_payments PRIMARY KEY,
    payment_code            NVARCHAR(40)   NOT NULL,  -- mã giao dịch nội bộ, nằm trong nội dung CK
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
    confirmed_by_user_id    BIGINT         NULL,      -- nhân viên xác nhận tiền mặt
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
-- Idempotency: một giao dịch ngân hàng chỉ gắn với một payment
CREATE UNIQUE INDEX ux_payments_provider_tx
    ON payments(provider, provider_transaction_id) WHERE provider_transaction_id IS NOT NULL;
-- Một membership không thể có 2 payment đang chờ/thành công cùng lúc
CREATE UNIQUE INDEX ux_payments_membership_open
    ON payments(membership_id) WHERE status IN ('PENDING', 'SUCCESS');
CREATE INDEX ix_payments_member_created ON payments(member_id, created_at);
CREATE INDEX ix_payments_status_expires ON payments(status, expires_at);
CREATE INDEX ix_payments_paid_at ON payments(paid_at);

/* ---------- PAYMENT WEBHOOK LOGS (nhật ký mọi webhook nhận được) ---------- */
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
