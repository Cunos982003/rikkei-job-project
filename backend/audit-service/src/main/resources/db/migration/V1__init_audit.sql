-- ==============================================================================
-- V1__init_audit.sql: Nhật ký chỉnh sửa & kiểm toán (Schema DDL & Triggers only)
-- ==============================================================================

-- 1. Lịch sử chỉnh sửa (edit_history)
CREATE TABLE IF NOT EXISTS edit_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    entity_type VARCHAR(30) NOT NULL CHECK (entity_type IN ('EVIDENCE', 'COMPETENCY_SCORE', 'PROFILE_BADGE', 'CANDIDATE_PROFILE', 'CERTIFICATE', 'EDUCATION', 'INTERNSHIP', 'PORTFOLIO_PROJECT')),
    entity_id UUID NOT NULL,
    action VARCHAR(20) NOT NULL,
    value_before JSONB,
    value_after JSONB,
    reason VARCHAR(500),
    actor_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_edit_history_entity ON edit_history(entity_type, entity_id);

-- 2. Nhật ký kiểm toán (audit_logs) - đa hình
CREATE TABLE IF NOT EXISTS audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_type VARCHAR(20) NOT NULL CHECK (actor_type IN ('USER', 'PARTNER', 'SYSTEM', 'STAFF', 'ADMIN')),
    actor_id UUID,
    action VARCHAR(100) NOT NULL,
    target_type VARCHAR(50) NOT NULL,
    target_id UUID,
    detail JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_actor ON audit_logs(actor_type, actor_id);
CREATE INDEX IF NOT EXISTS idx_audit_logs_target ON audit_logs(target_type, target_id);

-- Trigger chặn UPDATE/DELETE trên edit_history
DROP TRIGGER IF EXISTS trg_edit_history_immutable ON edit_history;
CREATE OR REPLACE FUNCTION prevent_modify() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Bảng % chỉ được thêm, không sửa/xoá', TG_TABLE_NAME;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_edit_history_immutable
BEFORE UPDATE OR DELETE ON edit_history
FOR EACH ROW EXECUTE FUNCTION prevent_modify();

-- Trigger chặn UPDATE/DELETE trên audit_logs
DROP TRIGGER IF EXISTS trg_audit_logs_immutable ON audit_logs;
CREATE TRIGGER trg_audit_logs_immutable
BEFORE UPDATE OR DELETE ON audit_logs
FOR EACH ROW EXECUTE FUNCTION prevent_modify();
