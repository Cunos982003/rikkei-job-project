ALTER TABLE evidence_reports
    ADD COLUMN IF NOT EXISTS assigned_mentor_id UUID,
    ADD COLUMN IF NOT EXISTS assigned_mentor_email VARCHAR(200),
    ADD COLUMN IF NOT EXISTS forwarded_by UUID,
    ADD COLUMN IF NOT EXISTS forwarded_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS admin_note TEXT;

CREATE INDEX IF NOT EXISTS idx_evidence_reports_assigned_mentor_status
    ON evidence_reports (assigned_mentor_id, status, created_at DESC);
