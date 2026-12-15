CREATE TABLE IF NOT EXISTS internship_placements (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL,
    user_id UUID NOT NULL,
    application_id UUID NOT NULL,
    batch_id VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PLACED',
    placed_by UUID,
    placed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    cancelled_by UUID,
    cancelled_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_internship_placements_job_user_status
    ON internship_placements(job_id, user_id, status);

CREATE INDEX IF NOT EXISTS idx_internship_placements_user_status
    ON internship_placements(user_id, status);
