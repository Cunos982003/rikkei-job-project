-- =============================================================================
-- RESET DEMO DATA CHO TOÀN BỘ 10 DATABASE RIKKEI JOBS (CHỈ DÀNH CHO DEMO/STAGING)
-- =============================================================================
-- Bắt buộc truyền cờ an toàn:
--   psql -U postgres -v ON_ERROR_STOP=1 -v ALLOW_DEMO_RESET=yes -f infra/seed/reset_demo_data.sql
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

\echo '>>> [1/10] Resetting auth_db (giữ system_settings)...'
\c auth_db
BEGIN;
TRUNCATE TABLE
    password_reset_tokens,
    used_sso_tickets,
    login_histories,
    users
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [2/10] Resetting profile_db (giữ score_source_weights)...'
\c profile_db
BEGIN;
TRUNCATE TABLE
    cv_sections,
    cvs,
    manual_overrides,
    external_records,
    contact_access_logs,
    contact_requests,
    portfolio_media,
    portfolio_projects,
    internship_tasks,
    internships,
    mentor_candidate_assignments,
    sync_run_sources,
    sync_runs,
    files,
    profile_edits,
    profile_reviews,
    certificates,
    educations,
    candidate_profiles,
    gdpr_erasure_jobs
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [3/10] Resetting job_db...'
\c job_db
BEGIN;
TRUNCATE TABLE
    internal_internship_proposal_messages,
    internal_internship_proposal_candidates,
    internal_internship_proposals,
    complaint_execution_logs,
    intern_disciplinary_restrictions,
    job_enrolled_candidates,
    job_shortlists,
    job_invitations,
    job_views,
    saved_jobs,
    match_scores,
    job_skills,
    company_actions,
    jobs,
    companies
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [4/10] Resetting assessment_db (giữ skills, skill_mappings, score_weights, badge_rules, evaluation_templates, evaluation_criteria)...'
\c assessment_db
BEGIN;
TRUNCATE TABLE
    evaluation_jd_skill_scores,
    evaluation_scores,
    evaluations,
    self_assessment_scores,
    self_assessments,
    assessment_attempts,
    assessment_questions,
    assessments,
    assessment_types,
    profile_badges,
    score_adjustments,
    candidate_composite_scores,
    skill_scores,
    skill_evidences,
    change_logs
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [5/10] Resetting recruitment_db (giữ internship_batches)...'
\c recruitment_db
BEGIN;
TRUNCATE TABLE
    interview_round_score_edits,
    interview_recordings,
    interview_schedules,
    interview_slots,
    interview_rounds,
    offers,
    employment_records,
    recruitment_status_history,
    recruitments,
    internship_placements,
    evaluation_links,
    contact_grants,
    interview_request_history,
    interview_requests,
    profile_access_logs,
    shortlists,
    partner_accounts
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [6/10] Resetting learning_db...'
\c learning_db
BEGIN;
TRUNCATE TABLE
    learning_path_steps,
    learning_paths,
    enrollments,
    gap_results,
    candidate_targets,
    position_skills,
    target_positions,
    course_skill_map,
    skill_course_mappings,
    courses,
    candidate_profiles
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [7/10] Resetting evidence_db...'
\c evidence_db
BEGIN;
TRUNCATE TABLE
    intern_complaint_histories,
    intern_complaints,
    violation_reports,
    evidence_reports
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [8/10] Resetting ai_db (giữ ai_config)...'
\c ai_db
BEGIN;
TRUNCATE TABLE
    chat_messages,
    chat_conversations,
    practice_questions,
    interview_practices,
    job_recommendations,
    ai_drafts,
    ai_usage,
    ai_draft_usage,
    ai_practice_usage,
    ai_logs
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [9/10] Resetting notification_db (giữ email_templates)...'
\c notification_db
BEGIN;
TRUNCATE TABLE
    notifications,
    system_announcements
RESTART IDENTITY CASCADE;
COMMIT;

\echo '>>> [10/10] Resetting audit_db (tạm tắt 2 trigger BEFORE TRUNCATE, bật lại ngay)...'
\c audit_db
BEGIN;
ALTER TABLE audit_logs DISABLE TRIGGER trg_audit_logs_no_truncate;
ALTER TABLE edit_history DISABLE TRIGGER trg_edit_history_no_truncate;
TRUNCATE TABLE audit_logs, edit_history RESTART IDENTITY;
ALTER TABLE audit_logs ENABLE TRIGGER trg_audit_logs_no_truncate;
ALTER TABLE edit_history ENABLE TRIGGER trg_edit_history_no_truncate;
COMMIT;

\echo '>>> DONE: Đã dọn sạch dữ liệu nghiệp vụ cả 10 DB và giữ nguyên toàn bộ cấu hình & trigger bất biến!'
