-- Existing trainers retain tier-based access until an admin chooses a specific list.
ALTER TABLE dbo.trainers ADD all_pt_packages BIT NOT NULL
    CONSTRAINT df_trainers_all_pt_packages DEFAULT 1;

CREATE TABLE dbo.trainer_packages (
    trainer_id BIGINT NOT NULL REFERENCES dbo.trainers(id),
    package_id BIGINT NOT NULL REFERENCES dbo.gym_packages(id),
    CONSTRAINT pk_trainer_packages PRIMARY KEY (trainer_id, package_id)
);
