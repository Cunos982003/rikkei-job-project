-- ==============================================================================
-- V27__gdpr_erasure_jobs.sql
-- M2-04: Bảng outbox gdpr_erasure_jobs để đảm bảo retry đồng bộ GDPR downstream
-- ==============================================================================

CREATE TABLE IF NOT EXISTS gdpr_erasure_jobs (
    user_id UUID PRIMARY KEY,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    pending_services TEXT,
    last_error TEXT,
    attempts INT NOT NULL DEFAULT 0,
    next_retry_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_gdpr_erasure_jobs_status
        CHECK (status IN ('PENDING', 'RETRY_PENDING', 'COMPLETED'))
);

CREATE INDEX IF NOT EXISTS idx_gdpr_erasure_jobs_retry
    ON gdpr_erasure_jobs (status, next_retry_at);
