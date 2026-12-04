-- ==============================================================================
-- V1__init_evidence.sql: Báo sai bằng chứng (Schema DDL only)
-- ==============================================================================

CREATE TABLE IF NOT EXISTS evidence_reports (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evidence_id UUID NOT NULL,
    user_id UUID NOT NULL,
    reporter_id UUID,
    reason TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED', 'REJECTED')),
    handled_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_evidence_reports_evidence ON evidence_reports(evidence_id);
CREATE INDEX IF NOT EXISTS idx_evidence_reports_user ON evidence_reports(user_id);
CREATE INDEX IF NOT EXISTS idx_evidence_reports_status ON evidence_reports(status);
