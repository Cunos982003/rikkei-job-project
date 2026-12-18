-- ==============================================================================
-- V2__audit_immutability_and_event_id.sql:
-- 1. Chặn TRUNCATE trên bảng audit_logs và edit_history (FOR EACH STATEMENT)
-- 2. Bổ sung cột event_id UNIQUE chống ghi trùng khi client retry
-- ==============================================================================

ALTER TABLE audit_logs
    ADD COLUMN IF NOT EXISTS event_id UUID;

CREATE UNIQUE INDEX IF NOT EXISTS uq_audit_logs_event_id
    ON audit_logs (event_id)
    WHERE event_id IS NOT NULL;

DROP TRIGGER IF EXISTS trg_audit_logs_no_truncate ON audit_logs;
CREATE TRIGGER trg_audit_logs_no_truncate
BEFORE TRUNCATE ON audit_logs
FOR EACH STATEMENT EXECUTE FUNCTION prevent_modify();

DROP TRIGGER IF EXISTS trg_edit_history_no_truncate ON edit_history;
CREATE TRIGGER trg_edit_history_no_truncate
BEFORE TRUNCATE ON edit_history
FOR EACH STATEMENT EXECUTE FUNCTION prevent_modify();
