-- Lookup for open PT slots and group classes, ordered consistently across pages.
CREATE INDEX ix_schedules_type_status_start
    ON dbo.schedules (personal_training, status, start_time, id)
    INCLUDE (booked_count, capacity, room_id, trainer_id);
