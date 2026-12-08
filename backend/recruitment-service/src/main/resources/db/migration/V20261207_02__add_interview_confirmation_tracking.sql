ALTER TABLE interview_schedules
    ADD COLUMN IF NOT EXISTS confirmation_status VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED',
    ADD COLUMN IF NOT EXISTS confirmation_token_hash VARCHAR(64),
    ADD COLUMN IF NOT EXISTS confirmation_sent_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS confirmed_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_interview_schedules_confirmation_token_hash
    ON interview_schedules (confirmation_token_hash)
    WHERE confirmation_token_hash IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_interview_schedules_pending_confirmation
    ON interview_schedules (status, confirmation_status)
    WHERE status = 'SCHEDULED' AND confirmation_status = 'PENDING';
