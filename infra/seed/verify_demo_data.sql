-- =============================================================================
-- VERIFY DEMO DATA INTEGRITY (10 DBs, Demo 04/01/2027)
-- Chạy: psql -U postgres -v ON_ERROR_STOP=1 -f infra/seed/verify_demo_data.sql
-- Mọi kiểm tra FAIL sẽ RAISE EXCEPTION ngay lập tức.
-- =============================================================================

\echo '=== [1/10] auth_db ==='
\c auth_db
SELECT role, COUNT(*) FROM users GROUP BY role ORDER BY role;
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM users) <> 21 THEN
        RAISE EXCEPTION 'auth_db.users phải có đúng 21 dòng';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM users
        WHERE email = 'ducanhn2810@gmail.com'
          AND status = 'ACTIVE'
          AND must_change_password = FALSE
          AND (
              left(password_hash, 4) IN ('$2a$', '$2b$', '$2y$')
              OR left(password_hash, 12) IN ('{bcrypt}$2a$', '{bcrypt}$2b$', '{bcrypt}$2y$')
              OR left(password_hash, 15) = '{argon2}$argon2'
          )
    ) THEN
        RAISE EXCEPTION 'Tài khoản ducanhn2810@gmail.com không hợp lệ hoặc mất password_hash (argon2/bcrypt)';
    END IF;
    IF EXISTS (SELECT 1 FROM users WHERE status <> 'ACTIVE' OR failed_login_count > 0) THEN
        RAISE EXCEPTION 'Có tài khoản demo bị khóa hoặc failed_login_count > 0';
    END IF;
    IF (SELECT COUNT(*) FROM system_settings) = 0 THEN
        RAISE EXCEPTION 'auth_db.system_settings bị rỗng!';
    END IF;
END $$;

\echo '=== [2/10] profile_db ==='
\c profile_db
SELECT visibility, COUNT(*) FROM candidate_profiles GROUP BY visibility ORDER BY visibility;
DO $$
DECLARE _cnt INT;
BEGIN
    IF (SELECT COUNT(*) FROM candidate_profiles) <> 10 THEN
        RAISE EXCEPTION 'profile_db.candidate_profiles phải có đúng 10 dòng';
    END IF;
    IF (SELECT COUNT(*) FROM cvs) <> 11 OR (SELECT COUNT(*) FROM files) <> 12 THEN
        RAISE EXCEPTION 'profile_db cvs (11) hoặc files (12) không khớp';
    END IF;
    IF EXISTS (SELECT 1 FROM cvs WHERE pdf_url IS NULL) THEN
        RAISE EXCEPTION 'profile_db còn CV thiếu pdf_url';
    END IF;
    IF EXISTS (SELECT 1 FROM certificates WHERE file_url IS NULL) THEN
        RAISE EXCEPTION 'profile_db còn chứng chỉ thiếu file_url';
    END IF;
    IF (SELECT COUNT(*) FROM external_records WHERE synced_at < NOW() - interval '2 hours') > 0 THEN
        RAISE EXCEPTION 'profile_db.external_records có bản ghi synced_at cũ > 2 giờ';
    END IF;
    IF to_regclass('public.gdpr_erasure_jobs') IS NOT NULL THEN
        EXECUTE 'SELECT COUNT(*) FROM gdpr_erasure_jobs' INTO _cnt;
        IF _cnt <> 0 THEN
            RAISE EXCEPTION 'profile_db.gdpr_erasure_jobs phải rỗng';
        END IF;
    END IF;
    IF (SELECT COUNT(*) FROM score_source_weights) = 0 THEN
        RAISE EXCEPTION 'profile_db.score_source_weights bị rỗng!';
    END IF;
END $$;

\echo '=== [3/10] job_db ==='
\c job_db
SELECT status, visibility, COUNT(*) FROM jobs GROUP BY status, visibility ORDER BY status, visibility;
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM companies) <> 6 THEN
        RAISE EXCEPTION 'job_db.companies phải có đúng 6 dòng';
    END IF;
    IF (SELECT COUNT(*) FROM jobs) <> 17 THEN
        RAISE EXCEPTION 'job_db.jobs phải có đúng 17 dòng';
    END IF;
    IF EXISTS (SELECT 1 FROM jobs WHERE visibility = 'PRIVATE' AND (owner_hr_id IS NULL OR assigned_mentor_id IS NULL OR ioc_batch_id IS NULL)) THEN
        RAISE EXCEPTION 'Private JD thiếu owner_hr_id / assigned_mentor_id / ioc_batch_id';
    END IF;
    IF EXISTS (SELECT 1 FROM jobs WHERE status = 'APPROVED' AND deadline <= DATE '2027-01-04') THEN
        RAISE EXCEPTION 'Có JD APPROVED hết hạn trước/vào ngày demo 04/01/2027';
    END IF;
    IF EXISTS (SELECT 1 FROM companies WHERE logo_url LIKE 'http%') THEN
        RAISE EXCEPTION 'Còn logo_url trỏ ra ngoài Internet (dicebear?)';
    END IF;
END $$;

\echo '=== [4/10] assessment_db ==='
\c assessment_db
SELECT 'skills' AS tbl, COUNT(*) FROM skills
UNION ALL SELECT 'skill_evidences', COUNT(*) FROM skill_evidences
UNION ALL SELECT 'skill_scores', COUNT(*) FROM skill_scores
UNION ALL SELECT 'evaluations', COUNT(*) FROM evaluations
UNION ALL SELECT 'profile_badges', COUNT(*) FROM profile_badges;
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM score_weights) <> 4 OR (SELECT SUM(weight) FROM score_weights) <> 100.00 THEN
        RAISE EXCEPTION 'assessment_db.score_weights không hợp lệ (phải có 4 nguồn tổng 100)';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM skills WHERE code = 'JAVA_CORE') THEN
        RAISE EXCEPTION 'Thiếu skill chuẩn JAVA_CORE';
    END IF;
    IF (SELECT COUNT(*) FROM skill_evidences) < 40 OR (SELECT COUNT(*) FROM evaluations) <> 6 THEN
        RAISE EXCEPTION 'assessment_db thiếu dữ liệu skill_evidences hoặc evaluations';
    END IF;
END $$;

\echo '=== [5/10] recruitment_db ==='
\c recruitment_db
SELECT status, COUNT(*) FROM recruitments GROUP BY status ORDER BY status;
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM recruitments) <> 10 THEN
        RAISE EXCEPTION 'recruitment_db.recruitments phải có đúng 10 dòng';
    END IF;
    IF EXISTS (SELECT 1 FROM recruitments WHERE cv_snapshot_url IS NULL) THEN
        RAISE EXCEPTION 'recruitment_db còn đơn ứng tuyển thiếu cv_snapshot_url';
    END IF;
    IF EXISTS (
        SELECT 1 FROM interview_schedules
        WHERE status = 'SCHEDULED' AND meet_url NOT LIKE '/interviews/room/%'
    ) THEN
        RAISE EXCEPTION 'meet_url của lịch SCHEDULED không khớp định dạng /interviews/room/<scheduleId>';
    END IF;
    IF EXISTS (
        SELECT 1 FROM interview_schedules
        WHERE status = 'SCHEDULED' AND (reminded_24h_at IS NULL OR reminded_1h_at IS NULL)
    ) THEN
        RAISE EXCEPTION 'Còn lịch SCHEDULED chưa pre-mark reminded_24h_at/reminded_1h_at (nguy cơ spam SMTP .test!)';
    END IF;
    IF EXISTS (
        SELECT 1 FROM interview_schedules s
        JOIN interview_slots sl ON sl.id = s.slot_id
        WHERE s.status = 'SCHEDULED' AND sl.start_at <= TIMESTAMPTZ '2027-01-04 00:00:00+07'
    ) THEN
        RAISE EXCEPTION 'Lịch phỏng vấn WebRTC nằm trước ngày demo 04/01/2027';
    END IF;
    IF EXISTS (
        SELECT 1 FROM offers WHERE status = 'SENT' AND response_deadline <= TIMESTAMPTZ '2027-01-05 00:00:00+07'
    ) THEN
        RAISE EXCEPTION 'Offer SENT hết hạn trước sau ngày demo 04/01/2027';
    END IF;
    IF (SELECT COUNT(*) FROM internship_batches WHERE status = 'IN_PROGRESS') <> 1 THEN
        RAISE EXCEPTION 'Phải có đúng 1 đợt IOC IN_PROGRESS (IOC-2026-B2)';
    END IF;
END $$;

\echo '=== [6/10] learning_db ==='
\c learning_db
SELECT status, COUNT(*) FROM enrollments GROUP BY status ORDER BY status;
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM courses) <> 4 OR (SELECT COUNT(*) FROM enrollments) <> 7 THEN
        RAISE EXCEPTION 'learning_db courses (4) hoặc enrollments (7) không khớp';
    END IF;
END $$;

\echo '=== [7/10] evidence_db ==='
\c evidence_db
SELECT 'evidence_reports' AS tbl, COUNT(*) FROM evidence_reports
UNION ALL SELECT 'violation_reports', COUNT(*) FROM violation_reports
UNION ALL SELECT 'intern_complaints', COUNT(*) FROM intern_complaints;
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM evidence_reports) <> 4 OR (SELECT COUNT(*) FROM intern_complaints) <> 4 THEN
        RAISE EXCEPTION 'evidence_db số lượng báo sai / khiếu nại không khớp';
    END IF;
END $$;

\echo '=== [8/10] ai_db ==='
\c ai_db
SELECT 'job_recommendations' AS tbl, COUNT(*) FROM job_recommendations
UNION ALL SELECT 'chat_conversations', COUNT(*) FROM chat_conversations
UNION ALL SELECT 'ai_drafts', COUNT(*) FROM ai_drafts
UNION ALL SELECT 'interview_practices', COUNT(*) FROM interview_practices
UNION ALL SELECT 'ai_logs', COUNT(*) FROM ai_logs;
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM ai_config) = 0 THEN
        RAISE EXCEPTION 'ai_db.ai_config bị rỗng!';
    END IF;
    IF EXISTS (SELECT 1 FROM ai_usage WHERE date IN (CURRENT_DATE, DATE '2027-01-04'))
       OR EXISTS (SELECT 1 FROM ai_draft_usage WHERE date IN (CURRENT_DATE, DATE '2027-01-04'))
       OR EXISTS (SELECT 1 FROM ai_practice_usage WHERE date IN (CURRENT_DATE, DATE '2027-01-04')) THEN
        RAISE EXCEPTION 'AI usage ngày hôm nay/ngày demo chưa về 0!';
    END IF;
END $$;

\echo '=== [9/10] notification_db ==='
\c notification_db
SELECT 'notifications' AS tbl, COUNT(*) FROM notifications
UNION ALL SELECT 'system_announcements', COUNT(*) FROM system_announcements
UNION ALL SELECT 'email_templates', COUNT(*) FROM email_templates;
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM email_templates) = 0 THEN
        RAISE EXCEPTION 'notification_db.email_templates bị rỗng!';
    END IF;
    IF (SELECT COUNT(*) FROM notifications) <> 30 OR (SELECT COUNT(*) FROM system_announcements WHERE status = 'SENT') <> 1 THEN
        RAISE EXCEPTION 'notification_db dữ liệu không khớp';
    END IF;
END $$;

\echo '=== [10/10] audit_db ==='
\c audit_db
SELECT tgname, tgenabled FROM pg_trigger
WHERE tgname IN ('trg_audit_logs_no_truncate', 'trg_edit_history_no_truncate', 'trg_audit_logs_immutable', 'trg_edit_history_immutable')
ORDER BY tgname;
DO $$
DECLARE _cnt INT;
BEGIN
    IF (SELECT COUNT(*) FROM audit_logs) <> 30 THEN
        RAISE EXCEPTION 'audit_db.audit_logs phải có đúng 30 dòng';
    END IF;
    IF to_regclass('public.edit_history') IS NOT NULL THEN
        EXECUTE 'SELECT COUNT(*) FROM edit_history' INTO _cnt;
        IF _cnt <> 8 THEN
            RAISE EXCEPTION 'audit_db.edit_history phải có đúng 8 dòng';
        END IF;
    END IF;
    IF EXISTS (
        SELECT 1 FROM pg_trigger
        WHERE tgname IN ('trg_audit_logs_no_truncate', 'trg_edit_history_no_truncate')
          AND tgenabled <> 'O'
    ) OR NOT EXISTS (
        SELECT 1 FROM pg_trigger
        WHERE tgname = 'trg_audit_logs_no_truncate'
          AND tgenabled = 'O'
    ) THEN
        RAISE EXCEPTION 'CRITICAL: Trigger chặn TRUNCATE trên audit_db chưa được ENABLE lại!';
    END IF;
END $$;

\echo '>>> VERIFY PASS: Toàn bộ 10/10 DB đạt chuẩn Demo 04/01/2027!'
