# Entity-Relationship Diagram (ERD)

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : "has"
    USERS ||--o| EMPLOYEES : "profile"
    USERS ||--o| MEMBERS : "profile"
    USERS ||--o{ CHAT_MESSAGES : "sends"

    MEMBERS ||--o{ MEMBERSHIPS : "subscribes"
    GYM_PACKAGES ||--o{ MEMBERSHIPS : "template"
    MEMBERSHIPS ||--o| MEMBERSHIPS : "renews"

    ROOMS ||--o{ SCHEDULES : "hosts"
    TRAINERS ||--o{ SCHEDULES : "teaches"

    MEMBERS ||--o{ BOOKINGS : "books"
    SCHEDULES ||--o{ BOOKINGS : "contains"

    MEMBERSHIPS ||--o{ PAYMENTS : "paid_by"
    MEMBERS ||--o{ PAYMENTS : "pays"
    PAYMENTS ||--o{ PAYMENT_WEBHOOK_LOGS : "audited_by"

    MEMBERS ||--o{ CHECK_INS : "attends"
    MEMBERSHIPS ||--o{ CHECK_INS : "validates"
    BOOKINGS ||--o{ CHECK_INS : "links"

    USERS {
        bigint id PK
        nvarchar email UK
        nvarchar password_hash
        nvarchar full_name
        nvarchar phone
        nvarchar role
        nvarchar status
    }
    EMPLOYEES {
        bigint id PK
        bigint user_id FK
        nvarchar employee_code UK
        nvarchar position
        nvarchar shift
        numeric salary
        nvarchar status
    }
    MEMBERS {
        bigint id PK
        bigint user_id FK
        nvarchar member_code UK
        nvarchar checkin_token UK
        date join_date
        nvarchar status
        bit deleted
    }
    GYM_PACKAGES {
        bigint id PK
        nvarchar code UK
        nvarchar name
        numeric price
        int duration_days
        int duration_months
        nvarchar status
        bit deleted
    }
    MEMBERSHIPS {
        bigint id PK
        bigint member_id FK
        bigint package_id FK
        nvarchar package_name
        int duration_days
        numeric price_at_purchase
        date start_date
        date end_date
        nvarchar status
    }
    ROOMS {
        bigint id PK
        nvarchar code UK
        nvarchar name
        int capacity
        nvarchar status
    }
    TRAINERS {
        bigint id PK
        nvarchar code UK
        nvarchar full_name
        nvarchar status
    }
    SCHEDULES {
        bigint id PK
        bigint room_id FK
        bigint trainer_id FK
        datetime2 start_time
        datetime2 end_time
        int capacity
        int booked_count
        nvarchar status
    }
    BOOKINGS {
        bigint id PK
        nvarchar booking_code UK
        bigint member_id FK
        bigint schedule_id FK
        nvarchar status
    }
    PAYMENTS {
        bigint id PK
        nvarchar payment_code UK
        bigint membership_id FK
        bigint member_id FK
        numeric amount
        nvarchar method
        nvarchar status
        nvarchar provider_transaction_id
    }
    PAYMENT_WEBHOOK_LOGS {
        bigint id PK
        bigint payment_id FK
        nvarchar provider
        nvarchar provider_transaction_id
        bit authenticated
        nvarchar result
    }
    CHECK_INS {
        bigint id PK
        bigint member_id FK
        bigint membership_id FK
        bigint booking_id FK
        datetime2 check_in_time
        datetime2 check_out_time
        nvarchar status
    }
    CHAT_MESSAGES {
        bigint id PK
        bigint user_id FK
        nvarchar sender
        nvarchar content
    }
```
