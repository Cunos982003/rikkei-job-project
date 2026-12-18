-- =============================================================================
-- MASTER SEED RUNNER CHO TOÀN BỘ HỆ THỐNG (PostgreSQL / psql)
-- Chạy từ thư mục gốc dự án hoặc trong Docker container Postgres:
--   psql -U postgres -f infra/seed/run_all_seeds.sql
--   docker exec -i <postgres_container> psql -U postgres -f /infra/seed/run_all_seeds.sql
-- Lưu ý: Dùng \ir để tự động resolve đúng thư mục chứa file này.
-- =============================================================================

\echo '>>> [1] Seeding auth_db (users + login_histories + tokens)...'
\c auth_db
\ir 01_seed_auth_db.sql

\echo '>>> [2] Seeding profile_db (profiles, educations, certs, internships, portfolios, UT-03, CVs)...'
\c profile_db
\ir 02_seed_profile_db.sql
\ir 09_seed_contact_access_control.sql
\ir 10_seed_cvs.sql

\echo '>>> [3] Seeding job_db (companies, jobs, job_skills, company_actions)...'
\c job_db
\ir 03_seed_job_db.sql
\ir 08_update_jobs_and_company_actions.sql

\echo '>>> [4] Seeding recruitment_db (recruitments, history, rounds, offers, employment_records + UT-06/UT-07)...'
\c recruitment_db
\ir 04_seed_recruitment_db.sql
\ir ut06_interview_scheduling_seed.sql
\ir ut07_offer_seed.sql

\echo '>>> [5] Seeding learning_db (target_positions, courses, mappings, enrollments, candidate_profiles)...'
\c learning_db
\ir 05_seed_learning_db.sql

\echo '>>> [6] Seeding assessment_db (types, assessments, questions, attempts, skills, mappings, weights, badges, scores, evidences)...'
\c assessment_db
\ir 06_seed_assessment_db.sql

\echo '>>> [7] Seeding ai_db (job_recommendations, ai_drafts)...'
\c ai_db
\ir 07_seed_ai_db.sql
\ir 11_seed_ai_drafts.sql

\echo '>>> DONE! Toàn bộ dữ liệu mẫu đã được nạp đồng bộ, an toàn!'
