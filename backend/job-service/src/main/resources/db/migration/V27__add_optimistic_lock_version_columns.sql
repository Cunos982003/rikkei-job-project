-- JOB-09: Add optimistic locking version columns for Job, InternalInternshipProposal, ComplaintExecutionLog
ALTER TABLE jobs ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE internal_internship_proposals ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE complaint_execution_logs ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
