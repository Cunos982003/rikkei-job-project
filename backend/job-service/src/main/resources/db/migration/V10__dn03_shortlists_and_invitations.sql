CREATE TABLE IF NOT EXISTS job_shortlists (
    job_id UUID NOT NULL,
    user_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (job_id, user_id)
);

CREATE TABLE IF NOT EXISTS job_invitations (
    id UUID PRIMARY KEY,
    job_id UUID NOT NULL,
    company_id UUID NOT NULL,
    candidate_user_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL,
    message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_job_invitations_job_candidate
    ON job_invitations(job_id, candidate_user_id);
CREATE INDEX IF NOT EXISTS idx_job_shortlists_job_id ON job_shortlists(job_id);
CREATE INDEX IF NOT EXISTS idx_job_invitations_job_id ON job_invitations(job_id);
CREATE INDEX IF NOT EXISTS idx_job_invitations_candidate ON job_invitations(candidate_user_id);

