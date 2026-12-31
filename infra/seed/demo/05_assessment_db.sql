-- =============================================================================
-- DEMO SEED 05: assessment_db (bảo toàn skills, skill_mappings, score_weights,
-- badge_rules, evaluation_templates, evaluation_criteria từ Flyway!)
-- Seed: assessment_types, assessments, questions, attempts, skill_evidences,
-- skill_scores, composite_scores, score_adjustments, profile_badges, evaluations,
-- evaluation_scores, evaluation_jd_skill_scores, self_assessments, change_logs.
-- Data-only. Giữ nguyên mapping ('PM','JAVA' -> JAVA_CORE) từ Flyway V18.
-- =============================================================================

-- Đảm bảo các kỹ năng bổ sung dùng trong JD/Skill Gap tồn tại (không đụng JAVA legacy)
INSERT INTO skills (code, name, "group", active) VALUES
    ('JAVA_CORE', 'Java Core', 'BACKEND', TRUE),
    ('SPRING_BOOT', 'Spring Boot', 'BACKEND', TRUE),
    ('SQL', 'SQL', 'DATABASE', TRUE),
    ('GIT', 'Git', 'TOOLS', TRUE),
    ('REACT', 'React', 'FRONTEND', TRUE),
    ('TYPESCRIPT', 'TypeScript', 'FRONTEND', TRUE),
    ('JAVASCRIPT', 'JavaScript', 'FRONTEND', TRUE),
    ('HTML_CSS', 'HTML/CSS', 'FRONTEND', TRUE),
    ('DOCKER', 'Docker', 'DEVOPS', TRUE),
    ('CI_CD', 'CI/CD', 'DEVOPS', TRUE),
    ('LINUX_BASH', 'Linux & Bash', 'DEVOPS', TRUE),
    ('TESTING', 'Kiểm thử & Chất lượng', 'QUALITY', TRUE),
    ('PYTHON', 'Python', 'BACKEND', TRUE),
    ('REACT_NATIVE', 'React Native', 'MOBILE', TRUE),
    ('MICROSERVICES', 'Microservices', 'BACKEND', TRUE),
    ('TEAMWORK', 'Làm việc nhóm', 'SOFT_SKILL', TRUE)
ON CONFLICT (code) DO NOTHING;

-- 2 assessment_types + 3 assessments + 15 questions + 8 attempts (nếu bảng tồn tại)
SELECT (
    to_regclass('public.assessment_types') IS NOT NULL
    AND to_regclass('public.assessments') IS NOT NULL
    AND to_regclass('public.assessment_questions') IS NOT NULL
    AND to_regclass('public.assessment_attempts') IS NOT NULL
) AS has_assessment_quiz_tables \gset
\if :has_assessment_quiz_tables
INSERT INTO assessment_types (id, code, name, description, duration_minutes, max_score, created_at) VALUES
    ('41000001-0000-4000-8000-000000000001', 'TECH_QUIZ', 'Đánh giá kiến thức kỹ thuật', 'Bài kiểm tra trắc nghiệm & tình huống chuyên môn', 45, 100, TIMESTAMPTZ '2026-10-01 08:00:00+07'),
    ('41000001-0000-4000-8000-000000000002', 'SYSTEM_DESIGN', 'Đánh giá thiết kế hệ thống', 'Bài đánh giá thiết kế kiến trúc & CSDL thực tế', 60, 100, TIMESTAMPTZ '2026-10-01 08:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 3 assessments
INSERT INTO assessments (id, type_id, title, description, instructions, passing_score, time_limit_minutes, is_active, created_by, created_at, updated_at) VALUES
    ('42000001-0000-4000-8000-000000000001', '41000001-0000-4000-8000-000000000001', 'Java Core & Spring Boot Assessment', 'Đánh giá Java 17, OOP, Stream API, Spring Data JPA & Security.', 'Hoàn thành 5 câu hỏi trong 30 phút.', 70, 30, TRUE, '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW()),
    ('42000001-0000-4000-8000-000000000002', '41000001-0000-4000-8000-000000000001', 'React 19 & TypeScript Assessment', 'Đánh giá Hooks, rendering, state và TypeScript generics.', 'Hoàn thành 5 câu hỏi trong 30 phút.', 70, 30, TRUE, '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW()),
    ('42000001-0000-4000-8000-000000000003', '41000001-0000-4000-8000-000000000002', 'SQL & System Design Cơ bản', 'Đánh giá chuẩn hóa dữ liệu, index PostgreSQL và API REST.', 'Hoàn thành 5 câu hỏi trong 40 phút.', 70, 40, TRUE, '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW())
ON CONFLICT (id) DO NOTHING;

-- 15 assessment_questions (5 câu/đề)
INSERT INTO assessment_questions (id, assessment_id, question_text, question_type, options, correct_answer, explanation, points, order_index, created_at) VALUES
    ('43000001-0000-4000-8000-000000000001', '42000001-0000-4000-8000-000000000001', 'Sự khác biệt chính giữa HashMap và ConcurrentHashMap trong Java là gì?', 'SINGLE_CHOICE', '["HashMap hỗ trợ multi-thread","ConcurrentHashMap an toàn đa luồng nhờ khóa phân mảnh","Cả hai cấm key null như nhau","HashMap chậm hơn"]'::jsonb, '"ConcurrentHashMap an toàn đa luồng nhờ khóa phân mảnh"'::jsonb, 'ConcurrentHashMap hỗ trợ đọc/ghi đồng thời an toàn.', 20, 1, NOW()),
    ('43000001-0000-4000-8000-000000000002', '42000001-0000-4000-8000-000000000001', 'Annotation nào dùng để quản lý giao dịch trong Spring?', 'SINGLE_CHOICE', '["@Component","@Transactional","@Async","@Bean"]'::jsonb, '"@Transactional"'::jsonb, 'Spring dùng proxy AOP cho @Transactional.', 20, 2, NOW()),
    ('43000001-0000-4000-8000-000000000003', '42000001-0000-4000-8000-000000000001', 'Có nên gọi HTTP sang service khác bên trong @Transactional không?', 'TRUE_FALSE', '["True","False"]'::jsonb, '"False"'::jsonb, 'Gọi HTTP giữ kết nối DB lâu dễ gây cạn pool; nên đẩy side-effect sang afterCommit.', 20, 3, NOW()),
    ('43000001-0000-4000-8000-000000000004', '42000001-0000-4000-8000-000000000001', 'Spring Boot 3 yêu cầu tối thiểu phiên bản Java nào?', 'SINGLE_CHOICE', '["Java 8","Java 11","Java 17","Java 21"]'::jsonb, '"Java 17"'::jsonb, 'Spring Boot 3 & Framework 6 đặt baseline Java 17.', 20, 4, NOW()),
    ('43000001-0000-4000-8000-000000000005', '42000001-0000-4000-8000-000000000001', 'HTTP Status phù hợp nhất khi xung đột optimistic locking (@Version)?', 'SINGLE_CHOICE', '["200 OK","404 Not Found","409 Conflict","500 Server Error"]'::jsonb, '"409 Conflict"'::jsonb, '409 Conflict biểu thị xung đột phiên bản tài nguyên.', 20, 5, NOW()),
    ('43000001-0000-4000-8000-000000000006', '42000001-0000-4000-8000-000000000002', 'Hook nào dùng để tránh tính toán lại giá trị tốn kém khi dependency không đổi?', 'SINGLE_CHOICE', '["useEffect","useMemo","useRef","useId"]'::jsonb, '"useMemo"'::jsonb, 'useMemo cache kết quả tính toán.', 20, 1, NOW()),
    ('43000001-0000-4000-8000-000000000007', '42000001-0000-4000-8000-000000000002', 'Trong TypeScript, kiểu nào an toàn hơn so với any?', 'SINGLE_CHOICE', '["Object","unknown","Function","void"]'::jsonb, '"unknown"'::jsonb, 'unknown bắt buộc thu hẹp kiểu trước khi sử dụng.', 20, 2, NOW()),
    ('43000001-0000-4000-8000-000000000008', '42000001-0000-4000-8000-000000000002', 'Key trong list React nên là chỉ số mảng index khi danh sách có thể sắp xếp lại.', 'TRUE_FALSE', '["True","False"]'::jsonb, '"False"'::jsonb, 'Dùng ID ổn định thay vì index để tránh lỗi render state.', 20, 3, NOW()),
    ('43000001-0000-4000-8000-000000000009', '42000001-0000-4000-8000-000000000002', 'Cleanup function trong useEffect chạy khi nào?', 'SINGLE_CHOICE', '["Chỉ khi khởi tạo","Trước lần effect kế tiếp và khi unmount","Chỉ khi lỗi","Không bao giờ"]'::jsonb, '"Trước lần effect kế tiếp và khi unmount"'::jsonb, 'Tránh memory leak timer/WebSocket/subscription.', 20, 4, NOW()),
    ('43000001-0000-4000-8000-000000000010', '42000001-0000-4000-8000-000000000002', 'Để chia sẻ state xác thực nhẹ trong SPA có thể kết hợp Context hoặc TanStack Query.', 'TRUE_FALSE', '["True","False"]'::jsonb, '"True"'::jsonb, 'Context giữ auth/theme, TanStack Query quản lý server state.', 20, 5, NOW()),
    ('43000001-0000-4000-8000-000000000011', '42000001-0000-4000-8000-000000000003', 'Partial unique index trong PostgreSQL hữu ích khi nào?', 'SINGLE_CHOICE', '["Chỉ mã hóa cột","Ép duy nhất trên tập con dòng thỏa điều kiện WHERE","Thay thế PRIMARY KEY","Tự động partition"]'::jsonb, '"Ép duy nhất trên tập con dòng thỏa điều kiện WHERE"'::jsonb, 'Ví dụ: chỉ 1 lịch phỏng vấn SCHEDULED cho mỗi round.', 20, 1, NOW()),
    ('43000001-0000-4000-8000-000000000012', '42000001-0000-4000-8000-000000000003', 'Transactional Outbox giải quyết vấn đề gì?', 'SINGLE_CHOICE', '["Tăng RAM JVM","Đảm bảo nhất quán DB và gửi sự kiện/tác vụ phụ","Thay JWT","Nén ảnh PNG"]'::jsonb, '"Đảm bảo nhất quán DB và gửi sự kiện/tác vụ phụ"'::jsonb, 'Tránh mất dữ liệu giữa commit DB và thông báo ngoài.', 20, 2, NOW()),
    ('43000001-0000-4000-8000-000000000013', '42000001-0000-4000-8000-000000000003', 'B-Tree index hiệu quả với mọi biểu thức LIKE %abc%.', 'TRUE_FALSE', '["True","False"]'::jsonb, '"False"'::jsonb, 'Wildcard đầu chuỗi thường không dùng được B-Tree index chuẩn.', 20, 3, NOW()),
    ('43000001-0000-4000-8000-000000000014', '42000001-0000-4000-8000-000000000003', 'Trong kiến trúc database-per-service, các service liên kết bằng gì?', 'SINGLE_CHOICE', '["Foreign key xuyên DB","Khóa logic UUID + API nội bộ","Shared table","Trigger cross-db"]'::jsonb, '"Khóa logic UUID + API nội bộ"'::jsonb, 'Đảm bảo loose coupling giữa các microservice.', 20, 4, NOW()),
    ('43000001-0000-4000-8000-000000000015', '42000001-0000-4000-8000-000000000003', 'Idempotency key giúp tránh xử lý trùng khi client retry request.', 'TRUE_FALSE', '["True","False"]'::jsonb, '"True"'::jsonb, 'Áp dụng cho notifications, payments và audit events.', 20, 5, NOW())
ON CONFLICT (id) DO NOTHING;

-- 8 assessment_attempts
INSERT INTO assessment_attempts (id, assessment_id, user_id, started_at, completed_at, score, max_score, percentage, status, answers, created_at, updated_at) VALUES
    ('44000001-0000-4000-8000-000000000001', '42000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', TIMESTAMPTZ '2026-10-05 09:00:00+07', TIMESTAMPTZ '2026-10-05 09:24:00+07', 88, 100, 88.00, 'GRADED', '{}'::jsonb, TIMESTAMPTZ '2026-10-05 09:00:00+07', NOW()),
    ('44000001-0000-4000-8000-000000000002', '42000001-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', TIMESTAMPTZ '2026-10-08 09:00:00+07', TIMESTAMPTZ '2026-10-08 09:25:00+07', 83, 100, 83.00, 'GRADED', '{}'::jsonb, TIMESTAMPTZ '2026-10-08 09:00:00+07', NOW()),
    ('44000001-0000-4000-8000-000000000003', '42000001-0000-4000-8000-000000000001', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', TIMESTAMPTZ '2026-10-05 14:00:00+07', TIMESTAMPTZ '2026-10-05 14:21:00+07', 92, 100, 92.00, 'GRADED', '{}'::jsonb, TIMESTAMPTZ '2026-10-05 14:00:00+07', NOW()),
    ('44000001-0000-4000-8000-000000000004', '42000001-0000-4000-8000-000000000001', 'f848319f-9e6e-4815-a697-2fe2400fd32f', TIMESTAMPTZ '2026-10-06 09:00:00+07', TIMESTAMPTZ '2026-10-06 09:29:00+07', 58, 100, 58.00, 'GRADED', '{}'::jsonb, TIMESTAMPTZ '2026-10-06 09:00:00+07', NOW()),
    ('44000001-0000-4000-8000-000000000005', '42000001-0000-4000-8000-000000000002', '6257a31f-e618-4ec1-ad25-67574b41a04e', TIMESTAMPTZ '2026-10-09 09:00:00+07', TIMESTAMPTZ '2026-10-09 09:22:00+07', 86, 100, 86.00, 'GRADED', '{}'::jsonb, TIMESTAMPTZ '2026-10-09 09:00:00+07', NOW()),
    ('44000001-0000-4000-8000-000000000006', '42000001-0000-4000-8000-000000000003', 'c633fa6f-51e7-4257-a13b-9bc051acab55', TIMESTAMPTZ '2026-11-12 09:00:00+07', TIMESTAMPTZ '2026-11-12 09:33:00+07', 80, 100, 80.00, 'GRADED', '{}'::jsonb, TIMESTAMPTZ '2026-11-12 09:00:00+07', NOW()),
    ('44000001-0000-4000-8000-000000000007', '42000001-0000-4000-8000-000000000001', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', TIMESTAMPTZ '2026-12-30 10:00:00+07', NULL, NULL, 100, NULL, 'IN_PROGRESS', '{}'::jsonb, TIMESTAMPTZ '2026-12-30 10:00:00+07', NOW()),
    ('44000001-0000-4000-8000-000000000008', '42000001-0000-4000-8000-000000000001', '6f7d791c-8ef0-4404-ab53-5871eb562621', TIMESTAMPTZ '2026-11-12 14:00:00+07', TIMESTAMPTZ '2026-11-12 14:26:00+07', 84, 100, 84.00, 'GRADED', '{}'::jsonb, TIMESTAMPTZ '2026-11-12 14:00:00+07', NOW())
ON CONFLICT (id) DO NOTHING;
\endif

-- skill_evidences (~42 rows, khớp 1-1 mock/data/{lms,exam,pm}.json cho std-001..std-010)
-- Đánh dấu ID cố định cho các bằng chứng được báo sai ở evidence_db (45000001-...0001, ...0009, ...0020, ...0030)
INSERT INTO skill_evidences (id, user_id, skill_id, source, source_ref, title, score, recorded_at, verified)
SELECT v.id::uuid, v.uid::uuid, s.id, v.src, v.sref, v.title, v.score, v.rec_at, v.ver
FROM (VALUES
    -- candidate1 (An, std-001)
    ('45000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'JAVA_CORE', 'LMS', 'std-001:JV-01', 'LMS Java Core & OOP (JV-01)', 88, TIMESTAMPTZ '2026-09-20 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000002', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'JAVA_CORE', 'EXAM', 'EXAM-JV-2026:std-001', 'Thi khảo thí Java Core', 88, TIMESTAMPTZ '2026-09-20 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000003', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'JAVA_CORE', 'INTERNSHIP', 'IOC-2026-B1:std-001', 'Nghiệm thu IOC-2026-B1 Banking Gateway', 86, TIMESTAMPTZ '2026-12-07 17:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000004', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'JAVA_CORE', 'MENTOR', 'eval-an-b1:JAVA_CORE', 'Đánh giá Mentor IOC B1 — Java Core', 90, TIMESTAMPTZ '2026-12-08 10:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000005', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'SPRING_BOOT', 'LMS', 'std-001:SB-01', 'LMS Spring Boot RESTful (SB-01)', 85, TIMESTAMPTZ '2026-10-05 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000006', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'SPRING_BOOT', 'EXAM', 'EXAM-SB-2026:std-001', 'Thi khảo thí Spring Boot', 85, TIMESTAMPTZ '2026-10-05 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000007', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'SPRING_BOOT', 'INTERNSHIP', 'IOC-2026-B1:std-001:sb', 'API Thanh toán IOC B1', 83, TIMESTAMPTZ '2026-12-07 17:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000008', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'SQL', 'LMS', 'std-001:DB-01', 'LMS SQL & PostgreSQL (DB-01)', 82, TIMESTAMPTZ '2026-09-25 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000009', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'SQL', 'EXAM', 'EXAM-DB-2026:std-001', 'Thi khảo thí SQL', 82, TIMESTAMPTZ '2026-09-25 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000010', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'GIT', 'LMS', 'std-001:GIT-01', 'LMS Git & GitHub (GIT-01)', 84, TIMESTAMPTZ '2026-09-18 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000011', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'DOCKER', 'SELF', 'self-an-docker', 'Tự khai kinh nghiệm Docker Compose', 72, TIMESTAMPTZ '2026-12-01 09:00:00+07', FALSE),
    -- candidate2 (Bình, std-002)
    ('45000001-0000-4000-8000-000000000012', '797c5663-386b-4e96-9112-6d3e414b4449', 'REACT', 'LMS', 'std-002:RC-01', 'LMS React 19 (RC-01)', 83, TIMESTAMPTZ '2026-10-08 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000013', '797c5663-386b-4e96-9112-6d3e414b4449', 'REACT', 'EXAM', 'EXAM-RC-2026:std-002', 'Thi khảo thí React', 83, TIMESTAMPTZ '2026-10-08 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000014', '797c5663-386b-4e96-9112-6d3e414b4449', 'TYPESCRIPT', 'LMS', 'std-002:TS-01', 'LMS TypeScript (TS-01)', 76, TIMESTAMPTZ '2026-10-12 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000015', '797c5663-386b-4e96-9112-6d3e414b4449', 'JAVASCRIPT', 'EXAM', 'EXAM-JS-2026:std-002', 'Thi khảo thí JavaScript', 82, TIMESTAMPTZ '2026-09-28 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000016', '797c5663-386b-4e96-9112-6d3e414b4449', 'HTML_CSS', 'EXAM', 'EXAM-FE-2026:std-002', 'Thi khảo thí HTML/CSS', 84, TIMESTAMPTZ '2026-09-22 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000017', '797c5663-386b-4e96-9112-6d3e414b4449', 'REACT', 'INTERNSHIP', 'IOC-2026-B1:std-002', 'Nghiệm thu IOC-2026-B1 E-Commerce UI', 81, TIMESTAMPTZ '2026-12-07 17:00:00+07', TRUE),
    -- candidate3 (Cường, std-003)
    ('45000001-0000-4000-8000-000000000018', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'JAVA_CORE', 'LMS', 'std-003:JV-01', 'LMS Java Core (JV-01)', 92, TIMESTAMPTZ '2026-09-20 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000019', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'JAVA_CORE', 'EXAM', 'EXAM-JV-2026:std-003', 'Thi khảo thí Java Core', 92, TIMESTAMPTZ '2026-09-20 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000020', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'SPRING_BOOT', 'EXAM', 'EXAM-SB-2026:std-003', 'Thi khảo thí Spring Boot', 89, TIMESTAMPTZ '2026-10-05 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000021', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'REACT', 'EXAM', 'EXAM-RC-2026:std-003', 'Thi khảo thí React', 85, TIMESTAMPTZ '2026-10-08 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000022', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'JAVA_CORE', 'INTERNSHIP', 'IOC-2026-B1:std-003', 'Nghiệm thu IOC-2026-B1 MVP (Top 1)', 91, TIMESTAMPTZ '2026-12-07 17:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000023', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'DOCKER', 'LMS', 'CRS-04:std-003', 'Hoàn thành khóa Docker bổ sung LMS', 80, TIMESTAMPTZ '2026-12-05 17:00:00+07', TRUE),
    -- candidate4 (Dung, std-004 — Skill Gap rõ rệt!)
    ('45000001-0000-4000-8000-000000000024', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'JAVA_CORE', 'LMS', 'std-004:JV-01', 'LMS Java Core (JV-01)', 65, TIMESTAMPTZ '2026-09-20 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000025', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'SPRING_BOOT', 'EXAM', 'EXAM-SB-2026:std-004', 'Thi khảo thí Spring Boot', 52, TIMESTAMPTZ '2026-10-05 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000026', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'SQL', 'EXAM', 'EXAM-DB-2026:std-004', 'Thi khảo thí SQL', 55, TIMESTAMPTZ '2026-09-25 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000027', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'DOCKER', 'LMS', 'std-004:DK-01', 'LMS Docker Cơ bản (DK-01)', 38, TIMESTAMPTZ '2026-10-12 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000028', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'SQL', 'INTERNSHIP', 'IOC-2026-B1:std-004', 'Nghiệm thu IOC-2026-B1', 62, TIMESTAMPTZ '2026-12-07 17:00:00+07', TRUE),
    -- candidate5 (Giang, std-005 — HIRED)
    ('45000001-0000-4000-8000-000000000029', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'REACT', 'LMS', 'std-005:RC-01', 'LMS React 19 (RC-01)', 86, TIMESTAMPTZ '2026-10-08 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000030', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'TYPESCRIPT', 'EXAM', 'EXAM-TS-2026:std-005', 'Thi khảo thí TypeScript', 82, TIMESTAMPTZ '2026-10-12 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000031', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'REACT', 'INTERNSHIP', 'IOC-2026-B1:std-005', 'Nghiệm thu IOC-2026-B1 Dashboard', 84, TIMESTAMPTZ '2026-12-07 17:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000032', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'TEAMWORK', 'MENTOR', 'eval-giang-b1:TEAMWORK', 'Đánh giá Mentor — Làm việc nhóm', 86, TIMESTAMPTZ '2026-12-08 10:00:00+07', TRUE),
    -- candidate6 (Hương, std-006 — IOC B2 PLACED)
    ('45000001-0000-4000-8000-000000000033', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'JAVA_CORE', 'LMS', 'std-006:JV-01', 'LMS Java Core (JV-01)', 78, TIMESTAMPTZ '2026-11-10 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000034', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'REACT', 'EXAM', 'EXAM-RC-2026:std-006', 'Thi khảo thí React', 81, TIMESTAMPTZ '2026-11-14 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000035', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'GIT', 'LMS', 'std-006:GIT-01', 'LMS Git & GitHub', 82, TIMESTAMPTZ '2026-11-15 09:00:00+07', TRUE),
    -- candidate7..10
    ('45000001-0000-4000-8000-000000000036', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'JAVA_CORE', 'EXAM', 'EXAM-JV-2026:std-007', 'Thi khảo thí Java Core', 74, TIMESTAMPTZ '2026-11-12 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000037', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'SQL', 'EXAM', 'EXAM-DB-2026:std-007', 'Thi khảo thí SQL', 72, TIMESTAMPTZ '2026-11-18 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000038', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'TESTING', 'EXAM', 'EXAM-QA-2026:std-008', 'Thi khảo thí QA Automation', 76, TIMESTAMPTZ '2026-11-15 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000039', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'SQL', 'EXAM', 'EXAM-DB-2026:std-008', 'Thi khảo thí SQL', 65, TIMESTAMPTZ '2026-11-18 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000040', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'JAVA_CORE', 'EXAM', 'EXAM-JV-2026:std-009', 'Thi khảo thí Java Core', 84, TIMESTAMPTZ '2026-11-12 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000041', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'SPRING_BOOT', 'EXAM', 'EXAM-SB-2026:std-009', 'Thi khảo thí Spring Boot', 80, TIMESTAMPTZ '2026-11-16 11:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000042', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'PYTHON', 'LMS', 'std-010:PY-01', 'LMS Python Phân tích Dữ liệu', 62, TIMESTAMPTZ '2026-11-10 09:00:00+07', TRUE),
    ('45000001-0000-4000-8000-000000000043', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'SQL', 'EXAM', 'EXAM-DB-2026:std-010', 'Thi khảo thí SQL', 64, TIMESTAMPTZ '2026-11-20 11:00:00+07', TRUE)
) AS v(id, uid, scode, src, sref, title, score, rec_at, ver)
JOIN skills s ON s.code = v.scode
ON CONFLICT (id) DO NOTHING;

-- skill_scores (level CHECK: 'Cơ bản' | 'Khá' | 'Vững' | 'Nâng cao')
INSERT INTO skill_scores (user_id, skill_id, verified_score, self_score, level, updated_at)
SELECT v.uid::uuid, s.id, v.ver_sc, v.self_sc, v.lvl, NOW()
FROM (VALUES
    -- An
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'JAVA_CORE', 88, 92, 'Nâng cao'),
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'SPRING_BOOT', 84, 88, 'Vững'),
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'SQL', 82, 80, 'Vững'),
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'GIT', 84, 85, 'Vững'),
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'DOCKER', NULL, 72, 'Khá'),
    -- Bình
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'REACT', 83, 88, 'Vững'),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'TYPESCRIPT', 76, 80, 'Vững'),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'JAVASCRIPT', 82, 84, 'Vững'),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'HTML_CSS', 84, 90, 'Vững'),
    -- Cường
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'JAVA_CORE', 92, 90, 'Nâng cao'),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'SPRING_BOOT', 89, 88, 'Nâng cao'),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'REACT', 85, 84, 'Nâng cao'),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'SQL', 86, 85, 'Nâng cao'),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'DOCKER', 80, 78, 'Vững'),
    -- Dung (Skill Gap!)
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'JAVA_CORE', 65, 78, 'Khá'),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'SPRING_BOOT', 52, 70, 'Cơ bản'),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'SQL', 55, 68, 'Cơ bản'),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'DOCKER', 38, 60, 'Cơ bản'),
    -- Giang (HIRED)
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'REACT', 85, 90, 'Nâng cao'),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'TYPESCRIPT', 82, 85, 'Vững'),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'JAVASCRIPT', 84, 86, 'Vững'),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'TEAMWORK', 86, 92, 'Nâng cao'),
    -- Hương (IOC B2)
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'JAVA_CORE', 78, 80, 'Vững'),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'SPRING_BOOT', 75, 78, 'Vững'),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'REACT', 81, 82, 'Vững'),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'GIT', 82, 84, 'Vững'),
    -- Hải
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'JAVA_CORE', 74, NULL, 'Khá'),
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'SQL', 72, NULL, 'Khá'),
    -- Khánh
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 'TESTING', 76, NULL, 'Vững'),
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 'SQL', 65, NULL, 'Khá'),
    -- Đặng Quốc Khánh
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'JAVA_CORE', 84, NULL, 'Vững'),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'SPRING_BOOT', 80, NULL, 'Vững'),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'SQL', 78, NULL, 'Vững'),
    -- Linh
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 'PYTHON', 62, NULL, 'Khá'),
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 'SQL', 64, NULL, 'Khá')
) AS v(uid, scode, ver_sc, self_sc, lvl)
JOIN skills s ON s.code = v.scode
ON CONFLICT (user_id, skill_id) DO UPDATE SET
    verified_score = EXCLUDED.verified_score, self_score = EXCLUDED.self_score,
    level = EXCLUDED.level, updated_at = NOW();

-- 10 candidate_composite_scores
INSERT INTO candidate_composite_scores (user_id, overall_score, level, verified_skill_count, updated_at) VALUES
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 85, 'Nâng cao', 4, NOW()),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 81, 'Vững', 4, NOW()),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 86, 'Nâng cao', 5, NOW()),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 53, 'Cơ bản', 4, NOW()),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 84, 'Vững', 4, NOW()),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 79, 'Vững', 4, NOW()),
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 73, 'Khá', 2, NOW()),
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 71, 'Khá', 2, NOW()),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 81, 'Vững', 3, NOW()),
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 63, 'Khá', 2, NOW())
ON CONFLICT (user_id) DO UPDATE SET
    overall_score = EXCLUDED.overall_score, level = EXCLUDED.level,
    verified_skill_count = EXCLUDED.verified_skill_count, updated_at = NOW();

-- 2 score_adjustments
INSERT INTO score_adjustments (id, user_id, skill_id, old_score, new_score, reason, admin_id, created_at, removed_at)
SELECT v.id::uuid, v.uid::uuid, s.id, v.old_sc, v.new_sc, v.reason, '7f07e166-c18f-41c0-9e4c-083c62812272', v.cat, NULL
FROM (VALUES
    ('46000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'JAVA_CORE', 85, 88, 'Cộng điểm hoàn thành bonus Unit Test IOC-2026-B1.', TIMESTAMPTZ '2026-12-09 10:00:00+07'),
    ('46000001-0000-4000-8000-000000000002', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'TEAMWORK', 83, 86, 'Ghi nhận hỗ trợ onboarding thành viên mới nhóm Dashboard.', TIMESTAMPTZ '2026-12-09 11:00:00+07')
) AS v(id, uid, scode, old_sc, new_sc, reason, cat)
JOIN skills s ON s.code = v.scode
ON CONFLICT (id) DO NOTHING;

-- profile_badges (dùng badge_rules từ Flyway V6 + bổ sung BR-JAVA-EXPERT/BR-IOC-COMPLETE fallback)
INSERT INTO profile_badges (id, user_id, badge_rule_id, granted_type, granted_at, revoked_at, grant_reason, grant_admin_id, revoke_reason, revoke_admin_id)
SELECT '47000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', br.id, 'AUTO', TIMESTAMPTZ '2026-12-08 10:30:00+07', NULL, NULL, NULL, NULL, NULL
FROM badge_rules br WHERE br.code = 'BR-JAVA-EXPERT'
ON CONFLICT (id) DO NOTHING;
INSERT INTO profile_badges (id, user_id, badge_rule_id, granted_type, granted_at, revoked_at, grant_reason, grant_admin_id, revoke_reason, revoke_admin_id)
SELECT '47000001-0000-4000-8000-000000000002', 'ed854c07-f3eb-48f1-a186-4e7135f54645', br.id, 'AUTO', TIMESTAMPTZ '2026-12-08 10:30:00+07', NULL, NULL, NULL, NULL, NULL
FROM badge_rules br WHERE br.code = 'BR-IOC-COMPLETE'
ON CONFLICT (id) DO NOTHING;
INSERT INTO profile_badges (id, user_id, badge_rule_id, granted_type, granted_at, revoked_at, grant_reason, grant_admin_id, revoke_reason, revoke_admin_id)
SELECT '47000001-0000-4000-8000-000000000003', '797c5663-386b-4e96-9112-6d3e414b4449', br.id, 'AUTO', TIMESTAMPTZ '2026-12-08 11:00:00+07', NULL, NULL, NULL, NULL, NULL
FROM badge_rules br WHERE br.code = 'BR-IOC-COMPLETE'
ON CONFLICT (id) DO NOTHING;
INSERT INTO profile_badges (id, user_id, badge_rule_id, granted_type, granted_at, revoked_at, grant_reason, grant_admin_id, revoke_reason, revoke_admin_id)
SELECT '47000001-0000-4000-8000-000000000004', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', br.id, 'AUTO', TIMESTAMPTZ '2026-12-08 11:15:00+07', NULL, NULL, NULL, NULL, NULL
FROM badge_rules br WHERE br.code = 'BR-JAVA-EXPERT'
ON CONFLICT (id) DO NOTHING;
INSERT INTO profile_badges (id, user_id, badge_rule_id, granted_type, granted_at, revoked_at, grant_reason, grant_admin_id, revoke_reason, revoke_admin_id)
SELECT '47000001-0000-4000-8000-000000000005', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', br.id, 'MANUAL', TIMESTAMPTZ '2026-12-09 09:00:00+07', NULL, 'Cấp thủ công Top 1 nhóm Rikkei Jobs MVP.', '7f07e166-c18f-41c0-9e4c-083c62812272', NULL, NULL
FROM badge_rules br WHERE br.code = 'BR-IOC-COMPLETE'
ON CONFLICT (id) DO NOTHING;
INSERT INTO profile_badges (id, user_id, badge_rule_id, granted_type, granted_at, revoked_at, grant_reason, grant_admin_id, revoke_reason, revoke_admin_id)
SELECT '47000001-0000-4000-8000-000000000006', '6257a31f-e618-4ec1-ad25-67574b41a04e', br.id, 'AUTO', TIMESTAMPTZ '2026-12-08 12:00:00+07', NULL, NULL, NULL, NULL, NULL
FROM badge_rules br WHERE br.code = 'BR-IOC-COMPLETE'
ON CONFLICT (id) DO NOTHING;
-- 1 huy hiệu đã thu hồi (demo lịch sử thu hồi trên candidate9)
INSERT INTO profile_badges (id, user_id, badge_rule_id, granted_type, granted_at, revoked_at, grant_reason, grant_admin_id, revoke_reason, revoke_admin_id)
SELECT '47000001-0000-4000-8000-000000000007', '6f7d791c-8ef0-4404-ab53-5871eb562621', br.id, 'MANUAL', TIMESTAMPTZ '2026-12-01 09:00:00+07', TIMESTAMPTZ '2026-12-05 16:00:00+07', 'Cấp nhầm đợt xét tuyển sớm.', '7f07e166-c18f-41c0-9e4c-083c62812272', 'Chưa đủ số nguồn bằng chứng tối thiểu theo quy chế.', '7f07e166-c18f-41c0-9e4c-083c62812272'
FROM badge_rules br WHERE br.code = 'BR-JAVA-EXPERT'
ON CONFLICT (id) DO NOTHING;

-- evaluations (TEMPLATE + JD_SKILL mode; candidate4 DRAFT để Mentor gửi live!)
INSERT INTO evaluations (
    id, version, template_id, user_id, mentor_id, context, batch_id, interview_round_id,
    period_label, status, overall_comment, submitted_at, created_at, updated_at,
    evaluation_mode, job_id, job_title_snapshot, company_name_snapshot, job_visibility_snapshot
)
SELECT v.id::uuid, 0,
       CASE WHEN v.mode = 'TEMPLATE' THEN COALESCE((SELECT id FROM evaluation_templates WHERE name = v.tpl_name LIMIT 1), (SELECT id FROM evaluation_templates ORDER BY created_at LIMIT 1)) ELSE NULL END,
       v.uid::uuid, v.mid::uuid, v.ctx, v.bid, NULL,
       v.plabel, v.st, v.cmt, v.sub_at, v.cat, NOW(),
       v.mode, v.jid::uuid, v.jtitle, v.cname, v.jvis
FROM (VALUES
    ('48000001-0000-4000-8000-000000000001', 'TEMPLATE', 'Java Backend – Thực tập', 'ed854c07-f3eb-48f1-a186-4e7135f54645', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'INTERNSHIP', 'IOC-2026-B1', 'Tổng kết IOC-2026-B1', 'SUBMITTED', 'Tư duy backend tốt, chủ động viết Unit Test và giải quyết bottleneck truy vấn.', TIMESTAMPTZ '2026-12-08 10:00:00+07', TIMESTAMPTZ '2026-12-06 09:00:00+07', 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway', 'Công ty Cổ phần Rikkeisoft', 'PRIVATE'),
    ('48000001-0000-4000-8000-000000000002', 'TEMPLATE', 'Frontend / Mobile – Thực tập', '797c5663-386b-4e96-9112-6d3e414b4449', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'INTERNSHIP', 'IOC-2026-B1', 'Tổng kết IOC-2026-B1', 'SUBMITTED', 'UI/UX sắc nét, hoàn thành tốt module giỏ hàng thời gian thực.', TIMESTAMPTZ '2026-12-08 10:30:00+07', TIMESTAMPTZ '2026-12-06 09:30:00+07', 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway', 'Công ty Cổ phần Rikkeisoft', 'PRIVATE'),
    ('48000001-0000-4000-8000-000000000003', 'TEMPLATE', 'Java Backend – Thực tập', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'INTERNSHIP', 'IOC-2026-B1', 'Tổng kết IOC-2026-B1', 'SUBMITTED', 'Xuất sắc cả kiến trúc microservices lẫn phối hợp nhóm.', TIMESTAMPTZ '2026-12-08 11:00:00+07', TIMESTAMPTZ '2026-12-06 10:00:00+07', 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway', 'Công ty Cổ phần Rikkeisoft', 'PRIVATE'),
    ('48000001-0000-4000-8000-000000000004', 'TEMPLATE', 'Java Backend – Thực tập', 'f848319f-9e6e-4815-a697-2fe2400fd32f', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'INTERNSHIP', 'IOC-2026-B1', 'Tổng kết IOC-2026-B1', 'DRAFT', 'Cần cải thiện Docker và tối ưu SQL trước khi gửi chính thức.', NULL, TIMESTAMPTZ '2026-12-28 10:00:00+07', 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway', 'Công ty Cổ phần Rikkeisoft', 'PRIVATE'),
    ('48000001-0000-4000-8000-000000000005', 'JD_SKILL', NULL, '6257a31f-e618-4ec1-ad25-67574b41a04e', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'INTERNSHIP', 'IOC-2026-B1', 'Chấm theo JD React FE', 'SUBMITTED', 'Đáp ứng vượt chuẩn kỹ năng JD React Frontend Developer.', TIMESTAMPTZ '2026-12-08 11:30:00+07', TIMESTAMPTZ '2026-12-06 11:00:00+07', 'd0000000-0000-4000-8000-000000000002', 'React Frontend Developer', 'Công ty Cổ phần Rikkeisoft', 'PUBLIC'),
    ('48000001-0000-4000-8000-000000000006', 'JD_SKILL', NULL, 'c633fa6f-51e7-4257-a13b-9bc051acab55', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'INTERNSHIP', 'IOC-2026-B2', 'Đánh giá giữa kỳ IOC B2', 'SUBMITTED', 'Tiến độ tốt trong giai đoạn đầu đợt IOC B2.', TIMESTAMPTZ '2026-12-27 17:00:00+07', TIMESTAMPTZ '2026-12-26 10:00:00+07', 'd0000000-0000-4000-8000-000000000092', 'Thực tập IOC B2 — Backend / Fullstack', 'Công ty Cổ phần Rikkeisoft', 'PRIVATE')
) AS v(id, mode, tpl_name, uid, mid, ctx, bid, plabel, st, cmt, sub_at, cat, jid, jtitle, cname, jvis)
ON CONFLICT (id) DO NOTHING;

-- evaluation_scores cho các phiếu TEMPLATE
INSERT INTO evaluation_scores (evaluation_id, criterion_id, score, comment)
SELECT e.id, ec.id,
       CASE e.id
           WHEN '48000001-0000-4000-8000-000000000001'::uuid THEN 88
           WHEN '48000001-0000-4000-8000-000000000002'::uuid THEN 82
           WHEN '48000001-0000-4000-8000-000000000003'::uuid THEN 92
           ELSE 60
       END,
       'Nhận xét mẫu từ Mentor trong đợt IOC-2026-B1.'
FROM evaluations e
JOIN evaluation_criteria ec ON ec.template_id = e.template_id
WHERE e.evaluation_mode = 'TEMPLATE'
ON CONFLICT (evaluation_id, criterion_id) DO NOTHING;

-- evaluation_jd_skill_scores cho các phiếu JD_SKILL (Giang & Hương)
INSERT INTO evaluation_jd_skill_scores (id, evaluation_id, skill_id, job_skill_ref, skill_code, skill_name, required, min_score, weight, score, comment, created_at)
SELECT v.id::uuid, v.eid::uuid, s.id, s.id::text, s.code, s.name, v.req, v.min_sc, 1.00, v.sc, v.cmt, NOW()
FROM (VALUES
    ('48100001-0000-4000-8000-000000000001', '48000001-0000-4000-8000-000000000005', 'REACT', TRUE, 75, 86, 'Tối ưu render tốt.'),
    ('48100001-0000-4000-8000-000000000002', '48000001-0000-4000-8000-000000000005', 'TYPESCRIPT', TRUE, 70, 82, 'Typed chặt chẽ.'),
    ('48100001-0000-4000-8000-000000000003', '48000001-0000-4000-8000-000000000005', 'JAVASCRIPT', TRUE, 75, 84, 'Nắm vững async.'),
    ('48100001-0000-4000-8000-000000000004', '48000001-0000-4000-8000-000000000006', 'JAVA_CORE', TRUE, 70, 78, 'Ổn định.'),
    ('48100001-0000-4000-8000-000000000005', '48000001-0000-4000-8000-000000000006', 'SPRING_BOOT', TRUE, 65, 76, 'Triển khai API đúng chuẩn.'),
    ('48100001-0000-4000-8000-000000000006', '48000001-0000-4000-8000-000000000006', 'REACT', TRUE, 65, 81, 'Component rõ ràng.'),
    ('48100001-0000-4000-8000-000000000007', '48000001-0000-4000-8000-000000000006', 'GIT', FALSE, 60, 82, 'Commit message sạch.')
) AS v(id, eid, scode, req, min_sc, sc, cmt)
JOIN skills s ON s.code = v.scode
ON CONFLICT (evaluation_id, job_skill_ref) DO NOTHING;

-- 4 self_assessments + scores (so sánh Verified vs Self!)
INSERT INTO self_assessments (id, user_id, template_id, submitted_at)
SELECT v.id::uuid, v.uid::uuid, COALESCE((SELECT id FROM evaluation_templates WHERE name = v.tpl LIMIT 1), (SELECT id FROM evaluation_templates ORDER BY created_at LIMIT 1)), v.sub_at
FROM (VALUES
    ('49000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'Java Backend – Thực tập', TIMESTAMPTZ '2026-12-05 10:00:00+07'),
    ('49000001-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', 'Frontend / Mobile – Thực tập', TIMESTAMPTZ '2026-12-05 10:30:00+07'),
    ('49000001-0000-4000-8000-000000000003', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'Java Backend – Thực tập', TIMESTAMPTZ '2026-12-05 11:00:00+07'),
    ('49000001-0000-4000-8000-000000000004', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'Frontend / Mobile – Thực tập', TIMESTAMPTZ '2026-12-05 11:30:00+07')
) AS v(id, uid, tpl, sub_at)
ON CONFLICT (id) DO NOTHING;

INSERT INTO self_assessment_scores (assessment_id, skill_id, score, note)
SELECT v.aid::uuid, s.id, v.sc, v.note
FROM (VALUES
    ('49000001-0000-4000-8000-000000000001', 'JAVA_CORE', 92, 'Tự tin phần OOP & Stream API'),
    ('49000001-0000-4000-8000-000000000001', 'SPRING_BOOT', 88, 'Đã tự làm microservice'),
    ('49000001-0000-4000-8000-000000000001', 'SQL', 80, 'Muốn tối ưu thêm index'),
    ('49000001-0000-4000-8000-000000000002', 'REACT', 88, 'Thành thạo Hooks'),
    ('49000001-0000-4000-8000-000000000002', 'TYPESCRIPT', 80, 'Đang luyện generics'),
    ('49000001-0000-4000-8000-000000000003', 'JAVA_CORE', 78, 'Tự đánh giá cao hơn điểm thi'),
    ('49000001-0000-4000-8000-000000000003', 'SPRING_BOOT', 70, 'Cần luyện thêm Security'),
    ('49000001-0000-4000-8000-000000000003', 'SQL', 68, 'Đang bổ sung SQL nâng cao'),
    ('49000001-0000-4000-8000-000000000004', 'REACT', 90, 'Tự tin Recharts & bảng lớn'),
    ('49000001-0000-4000-8000-000000000004', 'TYPESCRIPT', 85, 'Sử dụng tốt strict mode')
) AS v(aid, scode, sc, note)
JOIN skills s ON s.code = v.scode
ON CONFLICT (assessment_id, skill_id) DO NOTHING;

-- 6 change_logs (entity IN 'PROFILE'|'EVIDENCE'|'SKILL'|'TEMPLATE'|'WEIGHT'|'SCORE_ADJUSTMENT')
INSERT INTO change_logs (id, entity, entity_id, field, old_value, new_value, reason, admin_id, created_at) VALUES
    ('4a000001-0000-4000-8000-000000000001', 'SCORE_ADJUSTMENT', '46000001-0000-4000-8000-000000000001', 'score', '85', '88', 'Cộng điểm bonus Unit Test IOC-2026-B1.', '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-12-09 10:00:00+07'),
    ('4a000001-0000-4000-8000-000000000002', 'SCORE_ADJUSTMENT', '46000001-0000-4000-8000-000000000002', 'score', '83', '86', 'Ghi nhận hỗ trợ onboarding.', '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-12-09 11:00:00+07'),
    ('4a000001-0000-4000-8000-000000000003', 'WEIGHT', '41000001-0000-4000-8000-000000000001', 'score_weights', '30/20/25/25', '25/25/25/25', 'Cân bằng 4 nguồn bằng chứng.', '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-11-01 09:00:00+07'),
    ('4a000001-0000-4000-8000-000000000004', 'EVIDENCE', '45000001-0000-4000-8000-000000000020', 'verified', 'false', 'true', 'Đối chiếu xong bảng điểm thi Spring Boot của std-003.', '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-10-06 09:00:00+07'),
    ('4a000001-0000-4000-8000-000000000005', 'SKILL', (SELECT id FROM skills WHERE code = 'JAVA_CORE' LIMIT 1), 'code', 'JAVA', 'JAVA_CORE', 'Chuẩn hóa mã kỹ năng JAVA -> JAVA_CORE.', '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-11-05 09:00:00+07'),
    ('4a000001-0000-4000-8000-000000000006', 'TEMPLATE', COALESCE((SELECT id FROM evaluation_templates WHERE name = 'Java Backend – Thực tập' LIMIT 1), (SELECT id FROM evaluation_templates ORDER BY created_at LIMIT 1)), 'active', 'false', 'true', 'Kích hoạt mẫu phiếu cho đợt IOC.', '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-09-12 09:00:00+07')
ON CONFLICT (id) DO NOTHING;
