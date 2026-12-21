-- ==============================================================================
-- V6__fix_evidence_reports_status_check.sql
-- EVID-01: Cho phép trạng thái 'FORWARDED_TO_MENTOR' trong evidence_reports.status
-- ==============================================================================

DO $$
DECLARE
    c_name TEXT;
BEGIN
    FOR c_name IN
        SELECT con.conname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
        WHERE nsp.nspname = current_schema()
          AND rel.relname = 'evidence_reports'
          AND con.contype = 'c'
          AND pg_get_constraintdef(con.oid) ILIKE '%status%'
    LOOP
        EXECUTE format('ALTER TABLE evidence_reports DROP CONSTRAINT IF EXISTS %I', c_name);
    END LOOP;
END $$;

ALTER TABLE evidence_reports
    ADD CONSTRAINT chk_evidence_reports_status
    CHECK (status IN ('OPEN', 'FORWARDED_TO_MENTOR', 'RESOLVED', 'REJECTED'));

