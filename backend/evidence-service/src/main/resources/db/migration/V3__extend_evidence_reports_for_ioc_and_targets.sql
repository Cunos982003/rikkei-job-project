-- ==============================================================================
-- V3__extend_evidence_reports_for_ioc_and_targets.sql
-- Hỗ trợ phân loại đối tượng báo sai (SKILL_EVIDENCE / INTERNSHIP) và tra cứu theo người gửi
-- ==============================================================================

ALTER TABLE evidence_reports
    ADD COLUMN IF NOT EXISTS target_type VARCHAR(30) NOT NULL DEFAULT 'SKILL_EVIDENCE',
    ADD COLUMN IF NOT EXISTS target_label VARCHAR(255);

CREATE INDEX IF NOT EXISTS idx_evidence_reports_reporter ON evidence_reports(reporter_id);
