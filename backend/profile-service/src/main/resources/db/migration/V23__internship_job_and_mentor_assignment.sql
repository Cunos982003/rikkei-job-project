-- V23: Link IOC internships to JD & Mentor ID + Mentor-Candidate Assignments table

ALTER TABLE internships
    ADD COLUMN IF NOT EXISTS job_id UUID,
    ADD COLUMN IF NOT EXISTS job_title VARCHAR(255),
    ADD COLUMN IF NOT EXISTS company_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS mentor_id UUID,
    ADD COLUMN IF NOT EXISTS source VARCHAR(30) NOT NULL DEFAULT 'PM';

CREATE INDEX IF NOT EXISTS idx_internships_mentor_id
    ON internships (mentor_id) WHERE mentor_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_internships_job_id
    ON internships (job_id) WHERE job_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS mentor_candidate_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    mentor_id UUID NOT NULL,
    mentor_email VARCHAR(200) NOT NULL,
    candidate_user_id UUID NOT NULL,
    batch_id VARCHAR(100) NOT NULL DEFAULT '',
    job_id UUID,
    source VARCHAR(30) NOT NULL DEFAULT 'IOC_PM',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    assigned_by UUID,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_mca_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX IF NOT EXISTS idx_mca_mentor_active
    ON mentor_candidate_assignments (mentor_id, status);
CREATE INDEX IF NOT EXISTS idx_mca_mentor_email_active
    ON mentor_candidate_assignments (LOWER(TRIM(mentor_email)), status);
CREATE INDEX IF NOT EXISTS idx_mca_candidate_active
    ON mentor_candidate_assignments (candidate_user_id, status);
