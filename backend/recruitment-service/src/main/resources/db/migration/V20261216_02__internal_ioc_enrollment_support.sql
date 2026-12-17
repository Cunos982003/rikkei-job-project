-- V20261216_02: Support Private JD internal IOC enrollment on recruitments and internship_placements

ALTER TABLE recruitments
    ADD COLUMN IF NOT EXISTS source VARCHAR(30) NOT NULL DEFAULT 'DIRECT_APPLY',
    ADD COLUMN IF NOT EXISTS ioc_batch_id VARCHAR(100);

CREATE INDEX IF NOT EXISTS idx_recruitments_user_job_status
    ON recruitments (user_id, job_id, status);

ALTER TABLE internship_placements
    ADD COLUMN IF NOT EXISTS source VARCHAR(30) NOT NULL DEFAULT 'STAFF_PLACED',
    ADD COLUMN IF NOT EXISTS mentor_id UUID,
    ADD COLUMN IF NOT EXISTS mentor_email VARCHAR(200);

CREATE INDEX IF NOT EXISTS idx_internship_placements_user_status
    ON internship_placements (user_id, status);

CREATE INDEX IF NOT EXISTS idx_internship_placements_mentor
    ON internship_placements (mentor_id, status) WHERE mentor_id IS NOT NULL;
