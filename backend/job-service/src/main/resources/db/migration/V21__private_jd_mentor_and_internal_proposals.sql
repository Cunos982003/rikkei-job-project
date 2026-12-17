-- V21: Private JD, Mentor Assignment, Enrolled Candidates & Internal Internship Proposals

ALTER TABLE jobs
    ADD COLUMN IF NOT EXISTS visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    ADD COLUMN IF NOT EXISTS assigned_mentor_id UUID,
    ADD COLUMN IF NOT EXISTS assigned_mentor_email VARCHAR(200),
    ADD COLUMN IF NOT EXISTS assigned_mentor_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS ioc_batch_id VARCHAR(100),
    ADD COLUMN IF NOT EXISTS ioc_batch_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS proposal_id UUID,
    ADD COLUMN IF NOT EXISTS ioc_sync_status VARCHAR(30),
    ADD COLUMN IF NOT EXISTS ioc_sync_error TEXT;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_jobs_visibility') THEN
        ALTER TABLE jobs ADD CONSTRAINT chk_jobs_visibility
            CHECK (visibility IN ('PUBLIC', 'PRIVATE'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_jobs_visibility_status
    ON jobs (visibility, status, deadline);
CREATE INDEX IF NOT EXISTS idx_jobs_assigned_mentor_id
    ON jobs (assigned_mentor_id) WHERE assigned_mentor_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_jobs_ioc_batch_id
    ON jobs (ioc_batch_id) WHERE ioc_batch_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS job_enrolled_candidates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_id UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    candidate_email VARCHAR(200),
    candidate_name VARCHAR(200),
    batch_id VARCHAR(100),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    enrolled_by UUID,
    enrolled_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    removed_at TIMESTAMPTZ,
    CONSTRAINT uq_job_enrolled_candidates UNIQUE (job_id, user_id),
    CONSTRAINT chk_job_enrolled_status CHECK (status IN ('ACTIVE', 'REMOVED'))
);

CREATE INDEX IF NOT EXISTS idx_job_enrolled_user_active
    ON job_enrolled_candidates (user_id, status);

CREATE TABLE IF NOT EXISTS internal_internship_proposals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    mentor_id UUID NOT NULL,
    mentor_email VARCHAR(200) NOT NULL,
    mentor_name VARCHAR(200),
    company_id UUID NOT NULL REFERENCES companies(id),
    target_hr_id UUID,
    title VARCHAR(255) NOT NULL,
    position VARCHAR(255) NOT NULL,
    ioc_batch_id VARCHAR(100) NOT NULL,
    ioc_batch_name VARCHAR(200),
    group_name VARCHAR(200),
    topic_name VARCHAR(300),
    duration_weeks INTEGER,
    start_date DATE,
    end_date DATE,
    message TEXT,
    hr_note TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_job_id UUID REFERENCES jobs(id) ON DELETE SET NULL,
    reviewed_by UUID,
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_proposal_status CHECK (status IN ('PENDING', 'IN_DISCUSSION', 'ACCEPTED', 'REJECTED', 'CANCELLED'))
);

CREATE INDEX IF NOT EXISTS idx_proposals_mentor_status
    ON internal_internship_proposals (mentor_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_proposals_company_status
    ON internal_internship_proposals (company_id, status, created_at DESC);

CREATE TABLE IF NOT EXISTS internal_internship_proposal_candidates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    proposal_id UUID NOT NULL REFERENCES internal_internship_proposals(id) ON DELETE CASCADE,
    user_id UUID NOT NULL,
    candidate_email VARCHAR(200),
    candidate_name VARCHAR(200),
    note VARCHAR(500),
    CONSTRAINT uq_proposal_candidate UNIQUE (proposal_id, user_id)
);

CREATE TABLE IF NOT EXISTS internal_internship_proposal_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    proposal_id UUID NOT NULL REFERENCES internal_internship_proposals(id) ON DELETE CASCADE,
    sender_id UUID NOT NULL,
    sender_role VARCHAR(20) NOT NULL,
    sender_name VARCHAR(200),
    content TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_proposal_messages_proposal
    ON internal_internship_proposal_messages (proposal_id, created_at ASC);
