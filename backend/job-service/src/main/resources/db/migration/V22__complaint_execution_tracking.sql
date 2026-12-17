-- V22: Complaint execution idempotency log & disciplinary restrictions by violation severity

ALTER TABLE job_enrolled_candidates
    ADD COLUMN IF NOT EXISTS removal_reason TEXT,
    ADD COLUMN IF NOT EXISTS source_complaint_id UUID;

CREATE INDEX IF NOT EXISTS idx_job_enrolled_batch_status
    ON job_enrolled_candidates (batch_id, status);

CREATE TABLE IF NOT EXISTS complaint_execution_logs (
    complaint_id UUID PRIMARY KEY,
    job_id UUID NOT NULL REFERENCES jobs(id) ON DELETE CASCADE,
    action_type VARCHAR(40) NOT NULL,
    violation_type VARCHAR(64) NOT NULL DEFAULT 'POLICY_VIOLATION',
    violating_user_id UUID NOT NULL,
    replacement_user_id UUID,
    sync_status VARCHAR(32) NOT NULL,
    sync_warnings TEXT,
    executed_by UUID,
    executed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS intern_disciplinary_restrictions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    source_complaint_id UUID NOT NULL UNIQUE,
    restriction_type VARCHAR(40) NOT NULL,
    scope_batch_id VARCHAR(64),
    reason TEXT,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    lifted_by UUID,
    lifted_at TIMESTAMPTZ,
    CONSTRAINT chk_intern_restrictions_type CHECK (
        restriction_type IN ('BATCH_SUSPENDED', 'GLOBAL_INTERNAL_REVOKED')
    )
);

CREATE INDEX IF NOT EXISTS idx_intern_restrictions_user_active
    ON intern_disciplinary_restrictions (user_id, active);
