CREATE TABLE trainer_bank_requests (
    id BIGINT IDENTITY PRIMARY KEY,
    trainer_id BIGINT NOT NULL REFERENCES trainers(id),
    bank_bin NVARCHAR(6) NOT NULL,
    bank_account NVARCHAR(19) NOT NULL,
    bank_holder NVARCHAR(100) NOT NULL,
    is_current BIT NOT NULL,
    status NVARCHAR(12) NOT NULL CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    submitted_at DATETIME2 NOT NULL,
    submitted_by BIGINT NULL REFERENCES users(id),
    reviewed_at DATETIME2 NULL,
    reviewed_by BIGINT NULL REFERENCES users(id),
    rejection_reason NVARCHAR(500) NULL,
    CONSTRAINT ck_trainer_bank_review CHECK (
        (status = 'PENDING' AND reviewed_by IS NULL AND reviewed_at IS NULL AND rejection_reason IS NULL)
        OR (status = 'APPROVED' AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL AND rejection_reason IS NULL)
        OR (status = 'REJECTED' AND reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL AND rejection_reason IS NOT NULL)
    )
);
CREATE UNIQUE INDEX ux_trainer_current_bank ON trainer_bank_requests(trainer_id) WHERE is_current = 1;
ALTER TABLE trainer_payouts ADD bank_request_id BIGINT NULL REFERENCES trainer_bank_requests(id);

-- Previously configured accounts have no recorded approval. Retain the data for explicit review.
INSERT INTO trainer_bank_requests(trainer_id, bank_bin, bank_account, bank_holder, is_current, status, submitted_at)
SELECT id, bank_bin, bank_account, bank_holder, 1, 'PENDING', SYSDATETIME()
FROM trainers
WHERE deleted = 0 AND bank_bin IS NOT NULL AND bank_account IS NOT NULL AND bank_holder IS NOT NULL;
