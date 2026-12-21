ALTER TABLE enrollments
    ADD COLUMN IF NOT EXISTS skill_synced BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE enrollments
SET skill_synced = TRUE
WHERE status = 'COMPLETED';
