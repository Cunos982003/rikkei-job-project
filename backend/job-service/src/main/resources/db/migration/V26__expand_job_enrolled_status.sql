-- =============================================================================
-- Job DB V26: Expand job_enrolled_candidates status CHECK constraint (Contract 5 / X3-02, X3-03)
-- =============================================================================

ALTER TABLE job_enrolled_candidates
    DROP CONSTRAINT IF EXISTS chk_job_enrolled_status;

ALTER TABLE job_enrolled_candidates
    ADD CONSTRAINT chk_job_enrolled_status
    CHECK (status IN ('ACTIVE', 'COMPLETED', 'CLOSED', 'REMOVED'));
