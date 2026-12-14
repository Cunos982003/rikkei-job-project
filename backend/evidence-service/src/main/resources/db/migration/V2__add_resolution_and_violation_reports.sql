ALTER TABLE evidence_reports
    ADD COLUMN IF NOT EXISTS resolution_note TEXT;

CREATE TABLE IF NOT EXISTS violation_reports (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    target_type VARCHAR(30) NOT NULL CHECK (target_type IN ('JOB_POSTING', 'COMPANY', 'USER')),
    target_id UUID NOT NULL,
    target_label VARCHAR(255),
    reporter_id UUID,
    category VARCHAR(50) NOT NULL,
    reason TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED', 'DISMISSED')),
    resolution_note TEXT,
    handled_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_violation_reports_status ON violation_reports(status);
CREATE INDEX IF NOT EXISTS idx_violation_reports_target ON violation_reports(target_type, target_id);
