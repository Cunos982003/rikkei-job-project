-- ==============================================================================
-- V8__saga_execution_and_compensation.sql
-- M2-03: Thêm trạng thái Saga trung gian (EXECUTING, COMPENSATION_PENDING)
--        trên intern_complaints & EXECUTING trên evidence_reports để chống split-brain
-- ==============================================================================

ALTER TABLE intern_complaints DROP CONSTRAINT IF EXISTS chk_intern_complaints_status;
ALTER TABLE intern_complaints
    ADD CONSTRAINT chk_intern_complaints_status CHECK (status IN (
        'PENDING_STAFF_REVIEW',
        'REJECTED_BY_STAFF',
        'ASSIGNED_TO_MENTOR',
        'PENDING_STAFF_APPROVAL',
        'EXECUTING',
        'REVISION_REQUIRED',
        'EXECUTION_FAILED',
        'COMPENSATION_PENDING',
        'EXECUTED',
        'CANCELLED'
    ));

ALTER TABLE evidence_reports DROP CONSTRAINT IF EXISTS chk_evidence_reports_status;
ALTER TABLE evidence_reports
    ADD CONSTRAINT chk_evidence_reports_status
    CHECK (status IN ('OPEN', 'FORWARDED_TO_MENTOR', 'EXECUTING', 'RESOLVED', 'REJECTED'));
