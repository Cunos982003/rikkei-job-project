-- V24: Support Staff-originated Private JD internal internship proposals targeting a specific company & HR

ALTER TABLE internal_internship_proposals
    ADD COLUMN IF NOT EXISTS created_by_role VARCHAR(20) NOT NULL DEFAULT 'MENTOR',
    ADD COLUMN IF NOT EXISTS created_by_user_id UUID,
    ADD COLUMN IF NOT EXISTS created_by_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS target_hr_email VARCHAR(200),
    ADD COLUMN IF NOT EXISTS target_hr_name VARCHAR(200);

CREATE INDEX IF NOT EXISTS idx_proposals_created_by_role_status
    ON internal_internship_proposals (created_by_role, status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_proposals_target_hr_id
    ON internal_internship_proposals (target_hr_id) WHERE target_hr_id IS NOT NULL;
