-- =============================================================================
-- RESET DEMO DATA CHO TOÀN BỘ 10 DATABASE RIKKEI JOBS (CHỈ DÀNH CHO DEMO/STAGING)
-- =============================================================================
-- Bắt buộc truyền cờ an toàn:
--   psql -U postgres -d postgres -v ON_ERROR_STOP=1 -v ALLOW_DEMO_RESET=yes -f infra/seed/reset_demo_data.sql
--
-- BẢO TOÀN TUYỆT ĐỐI:
--   - flyway_schema_history trên cả 10 DB
--   - role giám sát prometheus_exporter
--   - auth_db.system_settings
--   - profile_db.score_source_weights
--   - assessment_db.{score_weights, skills, skill_mappings, badge_rules, evaluation_templates, evaluation_criteria}
--   - recruitment_db.internship_batches (sẽ được cập nhật mốc ngày bởi demo/07_recruitment_db.sql)
--   - notification_db.email_templates
--   - ai_db.ai_config
--
-- Dùng truy vấn động pg_tables để tương thích cả DB khởi tạo mới lẫn DB Flyway baseline.
-- =============================================================================

\if :{?ALLOW_DEMO_RESET}
\else
  \echo 'ERROR: Thiếu biến ALLOW_DEMO_RESET=yes. Đã hủy thao tác để bảo vệ dữ liệu!'
  \quit 1
\endif

SELECT CASE
    WHEN :'ALLOW_DEMO_RESET' = 'yes' THEN 'OK'
    ELSE (SELECT (1/0)::text)
END AS _reset_guard \gset

\echo '>>> [1/10] Resetting auth_db (giữ system_settings, flyway_schema_history)...'
\c auth_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN ('flyway_schema_history', 'system_settings');
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [2/10] Resetting profile_db (giữ score_source_weights, flyway_schema_history)...'
\c profile_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN ('flyway_schema_history', 'score_source_weights');
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [3/10] Resetting job_db (giữ flyway_schema_history)...'
\c job_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN ('flyway_schema_history');
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [4/10] Resetting assessment_db (giữ skills, skill_mappings, score_weights, badge_rules, evaluation_templates, evaluation_criteria)...'
\c assessment_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN (
           'flyway_schema_history',
           'score_weights',
           'skills',
           'skill_mappings',
           'badge_rules',
           'evaluation_templates',
           'evaluation_criteria'
       );
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [5/10] Resetting recruitment_db (giữ internship_batches, flyway_schema_history)...'
\c recruitment_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN ('flyway_schema_history', 'internship_batches');
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [6/10] Resetting learning_db (giữ flyway_schema_history)...'
\c learning_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN ('flyway_schema_history');
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [7/10] Resetting evidence_db (giữ flyway_schema_history)...'
\c evidence_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN ('flyway_schema_history');
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [8/10] Resetting ai_db (giữ ai_config, flyway_schema_history)...'
\c ai_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN ('flyway_schema_history', 'ai_config');
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [9/10] Resetting notification_db (giữ email_templates, flyway_schema_history)...'
\c notification_db
BEGIN;
DO $$
DECLARE tbl_list TEXT;
BEGIN
    SELECT string_agg(format('%I.%I', schemaname, tablename), ', ' ORDER BY tablename)
      INTO tbl_list
      FROM pg_tables
     WHERE schemaname = 'public'
       AND tablename NOT IN ('flyway_schema_history', 'email_templates');
    IF tbl_list IS NOT NULL THEN
        EXECUTE 'TRUNCATE TABLE ' || tbl_list || ' RESTART IDENTITY CASCADE';
    END IF;
END $$;
COMMIT;

\echo '>>> [10/10] Resetting audit_db (tạm tắt trigger BEFORE TRUNCATE, bật lại ngay)...'
\c audit_db
BEGIN;
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_audit_logs_no_truncate') THEN
        ALTER TABLE audit_logs DISABLE TRIGGER trg_audit_logs_no_truncate;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_edit_history_no_truncate') THEN
        ALTER TABLE edit_history DISABLE TRIGGER trg_edit_history_no_truncate;
    END IF;

    IF to_regclass('public.audit_logs') IS NOT NULL THEN
        TRUNCATE TABLE audit_logs RESTART IDENTITY;
    END IF;
    IF to_regclass('public.edit_history') IS NOT NULL THEN
        TRUNCATE TABLE edit_history RESTART IDENTITY;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_audit_logs_no_truncate') THEN
        ALTER TABLE audit_logs ENABLE TRIGGER trg_audit_logs_no_truncate;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_edit_history_no_truncate') THEN
        ALTER TABLE edit_history ENABLE TRIGGER trg_edit_history_no_truncate;
    END IF;
END $$;
COMMIT;

\echo '>>> DONE: Đã dọn sạch dữ liệu nghiệp vụ cả 10 DB và giữ nguyên toàn bộ cấu hình & trigger bất biến!'
