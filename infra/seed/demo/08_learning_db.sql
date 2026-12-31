-- =============================================================================
-- DEMO SEED 08: learning_db (4 target_positions, 16 position_skills, 4 courses,
-- 10 course_skill_map, 8 skill_course_mappings, 10 candidate_profiles, 6 targets,
-- 12 gap_results, 7 enrollments, 2 learning_paths + 6 steps)
-- Data-only. Đồng bộ 1-1 khóa học LMS (CRS-01..CRS-04) trong mock/data/lms.json.
-- =============================================================================

INSERT INTO target_positions (id, code, name, description, created_at) VALUES
    ('51000001-0000-4000-8000-000000000001', 'JAVA_BACKEND_FRESHER', 'Java Backend Developer', 'Lộ trình lập trình viên Java Backend với Spring Boot, SQL, Docker và Git.', TIMESTAMPTZ '2026-09-01 08:00:00+07'),
    ('51000001-0000-4000-8000-000000000002', 'FRONTEND_REACT_FRESHER', 'React Frontend Developer', 'Lộ trình phát triển SPA hiện đại với React 19, TypeScript, JavaScript và HTML/CSS.', TIMESTAMPTZ '2026-09-01 08:00:00+07'),
    ('51000001-0000-4000-8000-000000000003', 'FULLSTACK', 'Fullstack Engineer', 'Kỹ sư làm chủ cả Backend Spring Boot và Frontend React.', TIMESTAMPTZ '2026-09-01 08:00:00+07'),
    ('51000001-0000-4000-8000-000000000004', 'DEVOPS_JUNIOR', 'DevOps Junior', 'Lộ trình Docker, CI/CD và vận hành Linux.', TIMESTAMPTZ '2026-09-01 08:00:00+07')
ON CONFLICT (code) DO NOTHING;

INSERT INTO position_skills (position_id, skill_id, skill_name, min_score, is_mandatory) VALUES
    ('51000001-0000-4000-8000-000000000001', 'JAVA_CORE', 'Java Core', 75, TRUE),
    ('51000001-0000-4000-8000-000000000001', 'SPRING_BOOT', 'Spring Boot', 75, TRUE),
    ('51000001-0000-4000-8000-000000000001', 'SQL', 'SQL', 70, TRUE),
    ('51000001-0000-4000-8000-000000000001', 'DOCKER', 'Docker', 70, FALSE),
    ('51000001-0000-4000-8000-000000000002', 'REACT', 'React', 75, TRUE),
    ('51000001-0000-4000-8000-000000000002', 'TYPESCRIPT', 'TypeScript', 70, TRUE),
    ('51000001-0000-4000-8000-000000000002', 'JAVASCRIPT', 'JavaScript', 75, TRUE),
    ('51000001-0000-4000-8000-000000000002', 'HTML_CSS', 'HTML/CSS', 70, FALSE),
    ('51000001-0000-4000-8000-000000000003', 'JAVA_CORE', 'Java Core', 75, TRUE),
    ('51000001-0000-4000-8000-000000000003', 'SPRING_BOOT', 'Spring Boot', 70, TRUE),
    ('51000001-0000-4000-8000-000000000003', 'REACT', 'React', 70, TRUE),
    ('51000001-0000-4000-8000-000000000003', 'SQL', 'SQL', 65, FALSE),
    ('51000001-0000-4000-8000-000000000004', 'DOCKER', 'Docker', 70, TRUE),
    ('51000001-0000-4000-8000-000000000004', 'CI_CD', 'CI/CD', 65, TRUE),
    ('51000001-0000-4000-8000-000000000004', 'LINUX_BASH', 'Linux & Bash', 65, FALSE),
    ('51000001-0000-4000-8000-000000000004', 'GIT', 'Git', 60, FALSE)
ON CONFLICT (position_id, skill_id) DO NOTHING;

-- 4 courses khớp chính xác CRS-01..CRS-04 trong mock/data/lms.json
INSERT INTO courses (id, code, name, description, level, created_at) VALUES
    ('52000001-0000-4000-8000-000000000001', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Spring Boot 3, RESTful API, Security, Microservices & Docker cơ bản.', 'INTERMEDIATE', TIMESTAMPTZ '2026-09-01 08:00:00+07'),
    ('52000001-0000-4000-8000-000000000002', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'React 19 Hooks, TypeScript, Tailwind CSS và quản lý state.', 'INTERMEDIATE', TIMESTAMPTZ '2026-09-01 08:00:00+07'),
    ('52000001-0000-4000-8000-000000000003', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL', 'Thiết kế schema, index nâng cao và tối ưu hiệu năng SQL.', 'INTERMEDIATE', TIMESTAMPTZ '2026-09-01 08:00:00+07'),
    ('52000001-0000-4000-8000-000000000004', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Docker Compose, GitHub Actions CI/CD và quản trị Linux.', 'BEGINNER', TIMESTAMPTZ '2026-09-01 08:00:00+07')
ON CONFLICT (code) DO NOTHING;

SELECT (to_regclass('public.course_skill_map') IS NOT NULL) AS has_course_skill_map \gset
\if :has_course_skill_map
INSERT INTO course_skill_map (course_id, skill_id, weight) VALUES
    ('52000001-0000-4000-8000-000000000001', 'SPRING_BOOT', 0.50),
    ('52000001-0000-4000-8000-000000000001', 'JAVA_CORE', 0.30),
    ('52000001-0000-4000-8000-000000000001', 'MICROSERVICES', 0.20),
    ('52000001-0000-4000-8000-000000000002', 'REACT', 0.50),
    ('52000001-0000-4000-8000-000000000002', 'TYPESCRIPT', 0.30),
    ('52000001-0000-4000-8000-000000000002', 'JAVASCRIPT', 0.20),
    ('52000001-0000-4000-8000-000000000003', 'SQL', 1.00),
    ('52000001-0000-4000-8000-000000000004', 'DOCKER', 0.50),
    ('52000001-0000-4000-8000-000000000004', 'CI_CD', 0.30),
    ('52000001-0000-4000-8000-000000000004', 'LINUX_BASH', 0.20)
ON CONFLICT (course_id, skill_id) DO NOTHING;
\endif

INSERT INTO skill_course_mappings (id, skill_id, lms_course_id, course_name, lesson_hint, level_from, level_to, created_at) VALUES
    ('53000001-0000-4000-8000-000000000001', 'JAVA_CORE', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Module 1: OOP & Stream API thực chiến', 0, 80, NOW()),
    ('53000001-0000-4000-8000-000000000002', 'SPRING_BOOT', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Module 2-3: REST API, JPA & Spring Security', 0, 85, NOW()),
    ('53000001-0000-4000-8000-000000000003', 'REACT', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Module 1-2: Hooks & State Management', 0, 85, NOW()),
    ('53000001-0000-4000-8000-000000000004', 'TYPESCRIPT', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Module 3: Generics & Strict Typing', 0, 80, NOW()),
    ('53000001-0000-4000-8000-000000000005', 'SQL', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL', 'Module 1-4: Index, EXPLAIN & Transaction', 0, 85, NOW()),
    ('53000001-0000-4000-8000-000000000006', 'DOCKER', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Module 1-2: Dockerfile & Docker Compose', 0, 80, NOW()),
    ('53000001-0000-4000-8000-000000000007', 'CI_CD', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Module 3: GitHub Actions Pipeline', 0, 80, NOW()),
    ('53000001-0000-4000-8000-000000000008', 'LINUX_BASH', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Module 4: Linux Shell & Monitoring', 0, 80, NOW())
ON CONFLICT (id) DO NOTHING;

-- 10 candidate_profiles (bản sao gọn khớp auth_db & profile_db)
INSERT INTO candidate_profiles (user_id, full_name, email, phone, class_code, course_name, created_at) VALUES
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'Nguyễn Văn An', 'candidate1@rikkeijobs.test', '0912345601', 'JV-2026-01', 'Khóa đào tạo Kỹ sư Phần mềm Java', NOW()),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'Trần Thị Bình', 'candidate2@rikkeijobs.test', '0912345602', 'FE-2026-01', 'Khóa đào tạo Kỹ sư Frontend React', NOW()),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Lê Hoàng Cường', 'candidate3@rikkeijobs.test', '0912345603', 'FS-2026-01', 'Khóa đào tạo Fullstack Enterprise', NOW()),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'Phạm Thu Dung', 'candidate4@rikkeijobs.test', '0912345604', 'JV-2026-01', 'Khóa đào tạo Kỹ sư Phần mềm Java', NOW()),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'Vũ Đức Giang', 'candidate5@rikkeijobs.test', '0912345605', 'FE-2026-01', 'Khóa đào tạo Kỹ sư Frontend React', NOW()),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'Đỗ Thị Hương', 'candidate6@rikkeijobs.test', '0912345606', 'FE-2026-02', 'Khóa đào tạo Fullstack Enterprise', NOW()),
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'Hoàng Văn Hải', 'candidate7@rikkeijobs.test', '0912345607', 'JV-2026-02', 'Khóa đào tạo Kỹ sư Phần mềm Java', NOW()),
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 'Bùi Thị Khánh', 'candidate8@rikkeijobs.test', '0912345608', 'QA-2026-01', 'Khóa đào tạo QA Automation Engineer', NOW()),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'Đặng Quốc Khánh', 'candidate9@rikkeijobs.test', '0912345609', 'JV-2026-02', 'Khóa đào tạo Kỹ sư Phần mềm Java', NOW()),
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 'Ngô Mai Linh', 'candidate10@rikkeijobs.test', '0912345610', 'DA-2026-01', 'Khóa đào tạo Data Analytics', NOW())
ON CONFLICT (user_id) DO UPDATE SET full_name = EXCLUDED.full_name, class_code = EXCLUDED.class_code;

-- 6 candidate_targets
INSERT INTO candidate_targets (user_id, target_type, position_id, job_id, chosen_at) VALUES
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'POSITION', '51000001-0000-4000-8000-000000000001', NULL, TIMESTAMPTZ '2026-10-15 09:00:00+07'),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'POSITION', '51000001-0000-4000-8000-000000000002', NULL, TIMESTAMPTZ '2026-10-16 09:00:00+07'),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'POSITION', '51000001-0000-4000-8000-000000000003', NULL, TIMESTAMPTZ '2026-10-17 09:00:00+07'),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'JOB', NULL, 'd0000000-0000-4000-8000-000000000001', TIMESTAMPTZ '2026-12-08 09:00:00+07'),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'POSITION', '51000001-0000-4000-8000-000000000003', NULL, TIMESTAMPTZ '2026-12-16 09:00:00+07'),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'POSITION', '51000001-0000-4000-8000-000000000001', NULL, TIMESTAMPTZ '2026-12-10 09:00:00+07')
ON CONFLICT (user_id) DO NOTHING;

-- 10 gap_results (nổi bật nhất ở candidate4 — Dung!)
INSERT INTO gap_results (id, user_id, target_type, target_id, skill_id, skill_name, required, current, gap, priority, computed_at) VALUES
    ('54000001-0000-4000-8000-000000000001', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'JOB', 'd0000000-0000-4000-8000-000000000001', 'DOCKER', 'Docker', 70, 38, 32, 'HIGH', NOW()),
    ('54000001-0000-4000-8000-000000000002', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'JOB', 'd0000000-0000-4000-8000-000000000001', 'SPRING_BOOT', 'Spring Boot', 75, 52, 23, 'HIGH', NOW()),
    ('54000001-0000-4000-8000-000000000003', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'JOB', 'd0000000-0000-4000-8000-000000000001', 'SQL', 'SQL', 70, 55, 15, 'MEDIUM', NOW()),
    ('54000001-0000-4000-8000-000000000004', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'JOB', 'd0000000-0000-4000-8000-000000000001', 'JAVA_CORE', 'Java Core', 75, 65, 10, 'MEDIUM', NOW()),
    ('54000001-0000-4000-8000-000000000005', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'POSITION', '51000001-0000-4000-8000-000000000001', 'DOCKER', 'Docker', 70, 0, 70, 'LOW', NOW()),
    ('54000001-0000-4000-8000-000000000006', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'POSITION', '51000001-0000-4000-8000-000000000003', 'SQL', 'SQL', 65, 0, 65, 'HIGH', NOW()),
    ('54000001-0000-4000-8000-000000000007', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'POSITION', '51000001-0000-4000-8000-000000000003', 'JAVA_CORE', 'Java Core', 75, 92, 0, 'LOW', NOW()),
    ('54000001-0000-4000-8000-000000000008', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'POSITION', '51000001-0000-4000-8000-000000000003', 'SPRING_BOOT', 'Spring Boot', 70, 89, 0, 'LOW', NOW()),
    ('54000001-0000-4000-8000-000000000009', '797c5663-386b-4e96-9112-6d3e414b4449', 'POSITION', '51000001-0000-4000-8000-000000000002', 'REACT', 'React', 75, 83, 0, 'LOW', NOW()),
    ('54000001-0000-4000-8000-000000000010', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'POSITION', '51000001-0000-4000-8000-000000000001', 'DOCKER', 'Docker', 70, 0, 70, 'LOW', NOW())
ON CONFLICT (id) DO NOTHING;

-- 7 enrollments (khớp 1-1 mock/data/lms.json!)
INSERT INTO enrollments (id, user_id, lms_course_id, skill_id, status, progress, score, enrolled_at, completed_at, skill_synced) VALUES
    ('55000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'CRS-01', 'SPRING_BOOT', 'COMPLETED', 100.00, 85.00, TIMESTAMPTZ '2026-10-10 08:00:00+07', TIMESTAMPTZ '2026-11-25 17:00:00+07', TRUE),
    ('55000001-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', 'CRS-02', 'REACT', 'COMPLETED', 100.00, 83.00, TIMESTAMPTZ '2026-10-12 08:00:00+07', TIMESTAMPTZ '2026-11-28 17:00:00+07', TRUE),
    ('55000001-0000-4000-8000-000000000003', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'CRS-01', 'SPRING_BOOT', 'COMPLETED', 100.00, 89.00, TIMESTAMPTZ '2026-10-05 08:00:00+07', TIMESTAMPTZ '2026-11-18 17:00:00+07', TRUE),
    ('55000001-0000-4000-8000-000000000004', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'CRS-04', 'DOCKER', 'COMPLETED', 100.00, 80.00, TIMESTAMPTZ '2026-10-20 08:00:00+07', TIMESTAMPTZ '2026-12-05 17:00:00+07', TRUE),
    ('55000001-0000-4000-8000-000000000005', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'CRS-04', 'DOCKER', 'IN_PROGRESS', 50.00, NULL, TIMESTAMPTZ '2026-12-10 08:00:00+07', NULL, FALSE),
    ('55000001-0000-4000-8000-000000000006', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'CRS-01', 'SPRING_BOOT', 'ENROLLED', 0.00, NULL, TIMESTAMPTZ '2026-12-22 08:00:00+07', NULL, FALSE),
    ('55000001-0000-4000-8000-000000000007', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'CRS-03', 'SQL', 'IN_PROGRESS', 65.00, NULL, TIMESTAMPTZ '2026-12-16 08:00:00+07', NULL, FALSE)
ON CONFLICT (id) DO NOTHING;

-- 2 learning_paths (tuân thủ partial unique uq_learning_paths_user_active: tối đa 1 ACTIVE/user)
INSERT INTO learning_paths (id, user_id, target_type, target_id, readiness_at_start, status, created_at) VALUES
    ('56000001-0000-4000-8000-000000000001', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'JOB', 'd0000000-0000-4000-8000-000000000001', 48.00, 'ACTIVE', TIMESTAMPTZ '2026-12-09 09:00:00+07'),
    ('56000001-0000-4000-8000-000000000002', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'POSITION', '51000001-0000-4000-8000-000000000003', 78.00, 'ARCHIVED', TIMESTAMPTZ '2026-10-01 09:00:00+07')
ON CONFLICT (id) DO NOTHING;

INSERT INTO learning_path_steps (id, path_id, step_order, skill_id, lms_course_id, status, done_at) VALUES
    ('56100001-0000-4000-8000-000000000001', '56000001-0000-4000-8000-000000000001', 1, 'DOCKER', 'CRS-04', 'DOING', NULL),
    ('56100001-0000-4000-8000-000000000002', '56000001-0000-4000-8000-000000000001', 2, 'SPRING_BOOT', 'CRS-01', 'TODO', NULL),
    ('56100001-0000-4000-8000-000000000003', '56000001-0000-4000-8000-000000000001', 3, 'SQL', 'CRS-03', 'TODO', NULL),
    ('56100001-0000-4000-8000-000000000004', '56000001-0000-4000-8000-000000000002', 1, 'JAVA_CORE', 'CRS-01', 'DONE', TIMESTAMPTZ '2026-11-18 17:00:00+07'),
    ('56100001-0000-4000-8000-000000000005', '56000001-0000-4000-8000-000000000002', 2, 'DOCKER', 'CRS-04', 'DONE', TIMESTAMPTZ '2026-12-05 17:00:00+07'),
    ('56100001-0000-4000-8000-000000000006', '56000001-0000-4000-8000-000000000002', 3, 'SQL', 'CRS-03', 'DONE', TIMESTAMPTZ '2026-12-06 17:00:00+07')
ON CONFLICT (id) DO NOTHING;
