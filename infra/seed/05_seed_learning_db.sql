-- =============================================================================
-- 05_seed_learning_db.sql : LEARNING SERVICE SEED DATA (learning_db)
-- Khớp 100% V1..V3 migrations + 18 khóa học (5 BE, 5 FE, 3 DevOps, 3 DB, 2 Bổ trợ)
-- =============================================================================
CREATE EXTENSION IF NOT EXISTS pgcrypto;
-- ==============================================================================
-- V1__init_learning_gap.sql: Khởi tạo bảng cho module Đào tạo bổ sung (DT-01)
-- ==============================================================================

-- 1. Bảng danh mục vị trí mục tiêu (Target Positions)
CREATE TABLE IF NOT EXISTS target_positions (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Bảng kỹ năng yêu cầu theo vị trí (Position Skills)
CREATE TABLE IF NOT EXISTS position_skills (
    position_id UUID NOT NULL,
    skill_id VARCHAR(64) NOT NULL,
    skill_name VARCHAR(255) NOT NULL,
    min_score INT NOT NULL,
    is_mandatory BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT pk_position_skills PRIMARY KEY (position_id, skill_id),
    CONSTRAINT fk_position_skills_position FOREIGN KEY (position_id) REFERENCES target_positions(id) ON DELETE CASCADE,
    CONSTRAINT chk_min_score CHECK (min_score >= 0 AND min_score <= 100)
);

CREATE INDEX IF NOT EXISTS idx_position_skills_pos ON position_skills(position_id);

-- 3. Bảng lưu mục tiêu nghề nghiệp của học viên (Candidate Targets)
CREATE TABLE IF NOT EXISTS candidate_targets (
    user_id UUID PRIMARY KEY,
    target_type VARCHAR(32) NOT NULL,
    position_id UUID,
    job_id VARCHAR(64),
    chosen_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_candidate_targets_position FOREIGN KEY (position_id) REFERENCES target_positions(id) ON DELETE SET NULL,
    CONSTRAINT chk_target_type CHECK (target_type IN ('POSITION', 'JOB'))
);

-- 4. Bảng lưu kết quả phân tích khoảng thiếu hụt năng lực (Gap Results)
CREATE TABLE IF NOT EXISTS gap_results (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    skill_id VARCHAR(64) NOT NULL,
    skill_name VARCHAR(255) NOT NULL,
    required INT NOT NULL,
    current INT NOT NULL,
    gap INT NOT NULL,
    priority VARCHAR(32) NOT NULL,
    computed_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_gap_target_type CHECK (target_type IN ('POSITION', 'JOB')),
    CONSTRAINT chk_gap_priority CHECK (priority IN ('HIGH', 'MEDIUM', 'LOW'))
);

CREATE INDEX IF NOT EXISTS idx_gap_results_user_target ON gap_results(user_id, target_id);

-- ==============================================================================
-- SEED DATA: 4 Vị trí mục tiêu mẫu chuẩn hóa
-- ==============================================================================

-- Vị trí 1: Java Backend Fresher
INSERT INTO target_positions (id, code, name, description, created_at)
VALUES (
    '11111111-1111-1111-1111-111111111101',
    'JAVA_BACKEND_FRESHER',
    'Java Backend Fresher',
    'Lộ trình đào tạo lập trình viên Java Backend Fresher chuyên sâu với Spring Boot, CSDL quan hệ và RESTful API.',
    CURRENT_TIMESTAMP
) ON CONFLICT (code) DO NOTHING;

INSERT INTO position_skills (position_id, skill_id, skill_name, min_score, is_mandatory) VALUES
('11111111-1111-1111-1111-111111111101', 'JAVA_CORE', 'Java Core', 75, TRUE),
('11111111-1111-1111-1111-111111111101', 'SPRING_BOOT', 'Spring Boot', 70, TRUE),
('11111111-1111-1111-1111-111111111101', 'SQL', 'SQL', 70, TRUE),
('11111111-1111-1111-1111-111111111101', 'REST_API', 'REST API', 70, TRUE),
('11111111-1111-1111-1111-111111111101', 'GIT', 'Git', 60, FALSE)
ON CONFLICT (position_id, skill_id) DO NOTHING;

-- Vị trí 2: Frontend ReactJS Fresher
INSERT INTO target_positions (id, code, name, description, created_at)
VALUES (
    '11111111-1111-1111-1111-111111111102',
    'FRONTEND_REACT_FRESHER',
    'Frontend ReactJS Fresher',
    'Lộ trình phát triển giao diện hiện đại với React 19, TypeScript và tối ưu UX/UI.',
    CURRENT_TIMESTAMP
) ON CONFLICT (code) DO NOTHING;

INSERT INTO position_skills (position_id, skill_id, skill_name, min_score, is_mandatory) VALUES
('11111111-1111-1111-1111-111111111102', 'REACT', 'ReactJS', 70, TRUE),
('11111111-1111-1111-1111-111111111102', 'JAVASCRIPT', 'JavaScript', 75, TRUE),
('11111111-1111-1111-1111-111111111102', 'HTML_CSS', 'HTML/CSS', 75, TRUE),
('11111111-1111-1111-1111-111111111102', 'TYPESCRIPT', 'TypeScript', 65, FALSE),
('11111111-1111-1111-1111-111111111102', 'TAILWIND_CSS', 'Tailwind CSS', 60, FALSE)
ON CONFLICT (position_id, skill_id) DO NOTHING;

-- Vị trí 3: Tester
INSERT INTO target_positions (id, code, name, description, created_at)
VALUES (
    '11111111-1111-1111-1111-111111111103',
    'TESTER',
    'Tester',
    'Lộ trình chuyên viên kiểm thử chất lượng phần mềm, viết test case và kiểm thử tự động cơ bản.',
    CURRENT_TIMESTAMP
) ON CONFLICT (code) DO NOTHING;

INSERT INTO position_skills (position_id, skill_id, skill_name, min_score, is_mandatory) VALUES
('11111111-1111-1111-1111-111111111103', 'TESTING', 'Testing', 75, TRUE),
('11111111-1111-1111-1111-111111111103', 'SQL', 'SQL', 60, TRUE),
('11111111-1111-1111-1111-111111111103', 'GIT', 'Git', 50, FALSE),
('11111111-1111-1111-1111-111111111103', 'TEAMWORK', 'Làm việc nhóm', 70, FALSE)
ON CONFLICT (position_id, skill_id) DO NOTHING;

-- Vị trí 4: Fullstack
INSERT INTO target_positions (id, code, name, description, created_at)
VALUES (
    '11111111-1111-1111-1111-111111111104',
    'FULLSTACK',
    'Fullstack',
    'Kỹ sư phần mềm Fullstack có khả năng làm chủ cả hệ thống Backend Spring Boot và Frontend ReactJS.',
    CURRENT_TIMESTAMP
) ON CONFLICT (code) DO NOTHING;

INSERT INTO position_skills (position_id, skill_id, skill_name, min_score, is_mandatory) VALUES
('11111111-1111-1111-1111-111111111104', 'JAVA_CORE', 'Java Core', 70, TRUE),
('11111111-1111-1111-1111-111111111104', 'SPRING_BOOT', 'Spring Boot', 65, TRUE),
('11111111-1111-1111-1111-111111111104', 'REACT', 'ReactJS', 65, TRUE),
('11111111-1111-1111-1111-111111111104', 'SQL', 'SQL', 65, TRUE),
('11111111-1111-1111-1111-111111111104', 'GIT', 'Git', 60, FALSE)
ON CONFLICT (position_id, skill_id) DO NOTHING;

-- ==============================================================================
-- V2__init_courses_and_skill_map.sql: Khóa học bổ sung & ánh xạ kỹ năng
-- ==============================================================================

-- 1. Bảng khóa học bổ sung
CREATE TABLE IF NOT EXISTS courses (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    level VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Bảng ánh xạ khóa học - kỹ năng
CREATE TABLE IF NOT EXISTS course_skill_map (
    course_id UUID NOT NULL,
    skill_id VARCHAR(64) NOT NULL,
    weight NUMERIC(3,2) NOT NULL CHECK (weight > 0 AND weight <= 1),
    PRIMARY KEY (course_id, skill_id),
    CONSTRAINT fk_course_skill_map_course FOREIGN KEY (course_id) REFERENCES courses(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_course_skill_map_course ON course_skill_map(course_id);

-- ==============================================================================
-- SEED DATA: 6 khóa học mẫu (4 từ lms.json + 2 synthetic)
-- ==============================================================================

INSERT INTO courses (id, code, name, description, level, created_at) VALUES
('22222222-2222-2222-2222-222222222201', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices',
 'Spring Boot, Microservices, Docker, Kafka cho backend enterprise', 'Tốt', CURRENT_TIMESTAMP),
('22222222-2222-2222-2222-222222222202', 'CRS-02', 'React 19 & Next.js Fullstack Architecture',
 'React 19, TypeScript, Tailwind CSS, Next.js cho frontend hiện đại', 'Tốt', CURRENT_TIMESTAMP),
('22222222-2222-2222-2222-222222222203', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL',
 'SQL nâng cao, PostgreSQL internals, query optimization, index design', 'Khá', CURRENT_TIMESTAMP),
('22222222-2222-2222-2222-222222222204', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux',
 'Containerization, pipeline CI/CD GitHub Actions, Linux administration', 'Khá', CURRENT_TIMESTAMP),
('22222222-2222-2222-2222-222222222205', 'CRS-05', 'Kiểm thử tự động & Chất lượng phần mềm',
 'JUnit 5, Mockito, test coverage, CI integration, mutation testing', 'Tốt', CURRENT_TIMESTAMP),
('22222222-2222-2222-2222-222222222206', 'CRS-06', 'Phân tích dữ liệu với Python',
 'Pandas, NumPy, visualisasi data, statistical analysis, Jupyter', 'Khá', CURRENT_TIMESTAMP)
ON CONFLICT (code) DO NOTHING;

-- Ánh xạ khóa học - kỹ năng (skill_id dùng code từ bảng skills)
INSERT INTO course_skill_map (course_id, skill_id, weight) VALUES
-- CRS-01: Spring Boot, Microservices, Docker, Kafka
('22222222-2222-2222-2222-222222222201', 'SPRING_BOOT', 0.35),
('22222222-2222-2222-2222-222222222201', 'MICROSERVICES', 0.30),
('22222222-2222-2222-2222-222222222201', 'DOCKER', 0.20),
('22222222-2222-2222-2222-222222222201', 'APACHE_KAFKA', 0.15),
-- CRS-02: React, TypeScript, Tailwind
('22222222-2222-2222-2222-222222222202', 'REACT', 0.40),
('22222222-2222-2222-2222-222222222202', 'TYPESCRIPT', 0.35),
('22222222-2222-2222-2222-222222222202', 'TAILWIND_CSS', 0.25),
-- CRS-03: SQL, PostgreSQL, Database Optimization
('22222222-2222-2222-2222-222222222203', 'SQL', 0.50),
('22222222-2222-2222-2222-222222222203', 'POSTGRESQL', 0.30),
('22222222-2222-2222-2222-222222222203', 'DATABASE_OPTIMIZATION', 0.20),
-- CRS-04: Docker, CI/CD, Linux
('22222222-2222-2222-2222-222222222204', 'DOCKER', 0.40),
('22222222-2222-2222-2222-222222222204', 'CI_CD', 0.35),
('22222222-2222-2222-2222-222222222204', 'LINUX_BASH', 0.25),
-- CRS-05: Testing, Java Core, CI/CD
('22222222-2222-2222-2222-222222222205', 'TESTING', 0.50),
('22222222-2222-2222-2222-222222222205', 'JAVA_CORE', 0.30),
('22222222-2222-2222-2222-222222222205', 'CI_CD', 0.20),
-- CRS-06: Python, SQL
('22222222-2222-2222-2222-222222222206', 'PYTHON', 0.60),
('22222222-2222-2222-2222-222222222206', 'SQL', 0.40)
ON CONFLICT (course_id, skill_id) DO NOTHING;

-- ==============================================================================
-- V3__init_dt02_enrollments_and_mappings.sql: Gợi ý khóa học LMS & Ghi danh (DT-02)
-- ==============================================================================

-- 1. Bảng ánh xạ kỹ năng - khóa học LMS (Skill Course Mappings)
CREATE TABLE IF NOT EXISTS skill_course_mappings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    skill_id VARCHAR(64) NOT NULL,
    lms_course_id VARCHAR(64) NOT NULL,
    course_name VARCHAR(255) NOT NULL,
    lesson_hint TEXT,
    level_from INT NOT NULL DEFAULT 0,
    level_to INT NOT NULL DEFAULT 100,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_skill_course UNIQUE (skill_id, lms_course_id),
    CONSTRAINT chk_level_range CHECK (level_from >= 0 AND level_to <= 100 AND level_from <= level_to)
);

CREATE INDEX IF NOT EXISTS idx_skill_course_mappings_skill ON skill_course_mappings(skill_id);

-- 2. Bảng ghi danh khóa học của học viên (Enrollments)
CREATE TABLE IF NOT EXISTS enrollments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    lms_course_id VARCHAR(64) NOT NULL,
    skill_id VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ENROLLED',
    progress NUMERIC(5,2) NOT NULL DEFAULT 0.00,
    score NUMERIC(5,2),
    enrolled_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    CONSTRAINT uq_enrollment_user_course UNIQUE (user_id, lms_course_id),
    CONSTRAINT chk_enrollment_status CHECK (status IN ('ENROLLED', 'IN_PROGRESS', 'COMPLETED', 'FAILED')),
    CONSTRAINT chk_enrollment_progress CHECK (progress >= 0.00 AND progress <= 100.00)
);

CREATE INDEX IF NOT EXISTS idx_enrollments_user_id ON enrollments(user_id);
CREATE INDEX IF NOT EXISTS idx_enrollments_user_status ON enrollments(user_id, status);

-- ==============================================================================
-- SEED DATA: Bảng ánh xạ khóa học gợi ý cho các kỹ năng cốt lõi
-- ==============================================================================

INSERT INTO skill_course_mappings (skill_id, lms_course_id, course_name, lesson_hint, level_from, level_to)
VALUES
    -- JAVA_CORE
    ('JAVA_CORE', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Bài 1-3: Ôn tập OOP, Concurrency & Stream API nâng cao', 0, 75),
    ('JAVA_CORE', 'CRS-05', 'Kiểm thử tự động & Chất lượng phần mềm', 'Bài 2-4: Unit Test Java với JUnit 5 và Mockito', 0, 80),

    -- SPRING_BOOT
    ('SPRING_BOOT', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Bài 4-8: Spring Data JPA, Security và Microservices Architecture', 0, 85),

    -- SQL & CSDL
    ('SQL', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL', 'Bài 1-5: Thiết kế Index, tối ưu câu truy vấn phức tạp và Transaction Isolation', 0, 80),
    ('POSTGRESQL', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL', 'Bài 3-6: PostgreSQL Internals, EXPLAIN ANALYZE và Partitioning', 0, 85),

    -- REACT & FRONTEND
    ('REACT', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Bài 1-6: React 19 Hooks, Server Components và State Management', 0, 80),
    ('JAVASCRIPT', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Bài 1-3: JavaScript ES6+, Async/Await và TypeScript cơ bản', 0, 70),
    ('TYPESCRIPT', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Bài 3-5: TypeScript nâng cao, Generics và Type Narrowing', 0, 75),
    ('HTML_CSS', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Bài 2-4: Responsive Layouts với Tailwind CSS & Modern CSS', 0, 70),
    ('TAILWIND_CSS', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Bài 4: Tailwind CSS chuyên sâu và tối ưu bundle kích thước nhỏ', 0, 75),

    -- TESTING
    ('TESTING', 'CRS-05', 'Kiểm thử tự động & Chất lượng phần mềm', 'Bài 1-7: TDD, BDD, Mockito và Test Coverage tối ưu', 0, 85),

    -- DEVOPS, DOCKER & CI/CD, GIT
    ('DOCKER', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Bài 1-3: Dockerfile đa tầng, Docker Compose cho microservices', 0, 80),
    ('CI_CD', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Bài 4-6: Xây dựng pipeline CI/CD GitHub Actions tự động hóa', 0, 80),
    ('LINUX_BASH', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Bài 1-2: Quản trị Linux dòng lệnh và shell scripting thực chiến', 0, 75),
    ('GIT', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Bài 1: Git Branching Strategy, Gitflow và giải quyết xung đột mã nguồn', 0, 70),

    -- PYTHON
    ('PYTHON', 'CRS-06', 'Phân tích dữ liệu với Python', 'Bài 1-5: Lập trình Python xử lý dữ liệu với Pandas và NumPy', 0, 80)
ON CONFLICT (skill_id, lms_course_id) DO NOTHING;

CREATE TABLE IF NOT EXISTS learning_paths (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    readiness_at_start NUMERIC(5,2) NOT NULL DEFAULT 0.00,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_learning_path_target_type CHECK (target_type IN ('POSITION', 'JOB')),
    CONSTRAINT chk_learning_path_status CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    CONSTRAINT chk_learning_path_readiness CHECK (readiness_at_start >= 0.00 AND readiness_at_start <= 100.00)
);

CREATE INDEX IF NOT EXISTS idx_learning_paths_user_id ON learning_paths(user_id);
CREATE INDEX IF NOT EXISTS idx_learning_paths_user_status ON learning_paths(user_id, status);

CREATE TABLE IF NOT EXISTS learning_path_steps (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    path_id UUID NOT NULL REFERENCES learning_paths(id) ON DELETE CASCADE,
    step_order INT NOT NULL CHECK (step_order > 0),
    skill_id VARCHAR(64) NOT NULL,
    lms_course_id VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'TODO' CHECK (status IN ('TODO', 'DOING', 'DONE')),
    done_at TIMESTAMPTZ,
    CONSTRAINT uq_path_step_order UNIQUE (path_id, step_order)
);

CREATE INDEX IF NOT EXISTS idx_learning_path_steps_path_id ON learning_path_steps(path_id);
CREATE INDEX IF NOT EXISTS idx_learning_path_steps_path_order ON learning_path_steps(path_id, step_order);

-- 2. 18 Courses
INSERT INTO courses (id, code, name, description, level, created_at) VALUES
    ('22222222-2222-2222-2222-222222222201', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Khóa học chuyên sâu thuộc nhóm BACKEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222207', 'CRS-07', 'Java Core & Lập trình Hướng đối tượng thực chiến', 'Khóa học chuyên sâu thuộc nhóm BACKEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Khá', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222208', 'CRS-08', 'Xây dựng RESTful API chuẩn Enterprise với Node.js', 'Khóa học chuyên sâu thuộc nhóm BACKEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Khá', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222209', 'CRS-09', 'Lập trình Golang & gRPC Hiệu năng cao', 'Khóa học chuyên sâu thuộc nhóm BACKEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222210', 'CRS-10', 'Kiến trúc Hệ thống Phân tán & Apache Kafka', 'Khóa học chuyên sâu thuộc nhóm BACKEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222202', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Khóa học chuyên sâu thuộc nhóm FRONTEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222211', 'CRS-11', 'HTML5, CSS3 & Tailwind CSS Chuyên sâu', 'Khóa học chuyên sâu thuộc nhóm FRONTEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Cơ bản', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222212', 'CRS-12', 'JavaScript ES6+ & Lập trình Bất đồng bộ', 'Khóa học chuyên sâu thuộc nhóm FRONTEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Khá', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222213', 'CRS-13', 'TypeScript Nâng cao & Design System cho Web', 'Khóa học chuyên sâu thuộc nhóm FRONTEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222214', 'CRS-14', 'Vue 3 & Pinia State Management Hiện đại', 'Khóa học chuyên sâu thuộc nhóm FRONTEND, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Khá', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222204', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Khóa học chuyên sâu thuộc nhóm DEVOPS, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Khá', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222215', 'CRS-15', 'Kubernetes Production & Helm Charts', 'Khóa học chuyên sâu thuộc nhóm DEVOPS, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222216', 'CRS-16', 'AWS Cloud Architecture & Terraform IaC', 'Khóa học chuyên sâu thuộc nhóm DEVOPS, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222203', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL', 'Khóa học chuyên sâu thuộc nhóm DATABASE, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222217', 'CRS-17', 'Thiết kế CSDL MySQL & Truy vấn SQL Nâng cao', 'Khóa học chuyên sâu thuộc nhóm DATABASE, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Khá', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222218', 'CRS-18', 'NoSQL với MongoDB & Caching tốc độ cao Redis', 'Khóa học chuyên sâu thuộc nhóm DATABASE, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Khá', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222205', 'CRS-05', 'Kiểm thử tự động & Chất lượng phần mềm', 'Khóa học chuyên sâu thuộc nhóm QA_DATA, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Tốt', NOW() - interval '30 days'),
    ('22222222-2222-2222-2222-222222222219', 'CRS-19', 'Kỹ năng Giao tiếp, Làm việc nhóm & Phỏng vấn IT', 'Khóa học chuyên sâu thuộc nhóm SOFT_SKILLS, thiết kế sát yêu cầu doanh nghiệp tuyển dụng tại Rikkei Jobs.', 'Cơ bản', NOW() - interval '30 days')
ON CONFLICT (code) DO NOTHING;

-- 3. 41 Course Skill Maps & 41 Skill Course Mappings
INSERT INTO course_skill_map (course_id, skill_id, weight) VALUES
    ('22222222-2222-2222-2222-222222222201', 'SPRING_BOOT', 0.45),
    ('22222222-2222-2222-2222-222222222201', 'MICROSERVICES', 0.35),
    ('22222222-2222-2222-2222-222222222201', 'JAVA_CORE', 0.20),
    ('22222222-2222-2222-2222-222222222207', 'JAVA_CORE', 0.60),
    ('22222222-2222-2222-2222-222222222207', 'DESIGN_PATTERNS', 0.40),
    ('22222222-2222-2222-2222-222222222208', 'NODEJS', 0.55),
    ('22222222-2222-2222-2222-222222222208', 'REST_API', 0.45),
    ('22222222-2222-2222-2222-222222222209', 'GOLANG', 0.60),
    ('22222222-2222-2222-2222-222222222209', 'GRPC', 0.40),
    ('22222222-2222-2222-2222-222222222210', 'APACHE_KAFKA', 0.50),
    ('22222222-2222-2222-2222-222222222210', 'SYSTEM_DESIGN', 0.50),
    ('22222222-2222-2222-2222-222222222202', 'REACT', 0.45),
    ('22222222-2222-2222-2222-222222222202', 'NEXTJS', 0.30),
    ('22222222-2222-2222-2222-222222222202', 'TYPESCRIPT', 0.25),
    ('22222222-2222-2222-2222-222222222211', 'HTML_CSS', 0.50),
    ('22222222-2222-2222-2222-222222222211', 'TAILWIND_CSS', 0.50),
    ('22222222-2222-2222-2222-222222222212', 'JAVASCRIPT', 0.70),
    ('22222222-2222-2222-2222-222222222212', 'TYPESCRIPT', 0.30),
    ('22222222-2222-2222-2222-222222222213', 'TYPESCRIPT', 0.60),
    ('22222222-2222-2222-2222-222222222213', 'REACT', 0.40),
    ('22222222-2222-2222-2222-222222222214', 'VUEJS', 0.65),
    ('22222222-2222-2222-2222-222222222214', 'JAVASCRIPT', 0.35),
    ('22222222-2222-2222-2222-222222222204', 'DOCKER', 0.45),
    ('22222222-2222-2222-2222-222222222204', 'CI_CD', 0.35),
    ('22222222-2222-2222-2222-222222222204', 'LINUX_BASH', 0.20),
    ('22222222-2222-2222-2222-222222222215', 'KUBERNETES', 0.65),
    ('22222222-2222-2222-2222-222222222215', 'DOCKER', 0.35),
    ('22222222-2222-2222-2222-222222222216', 'AWS', 0.60),
    ('22222222-2222-2222-2222-222222222216', 'TERRAFORM', 0.40),
    ('22222222-2222-2222-2222-222222222203', 'SQL', 0.45),
    ('22222222-2222-2222-2222-222222222203', 'POSTGRESQL', 0.35),
    ('22222222-2222-2222-2222-222222222203', 'DATABASE_OPTIMIZATION', 0.20),
    ('22222222-2222-2222-2222-222222222217', 'MYSQL', 0.55),
    ('22222222-2222-2222-2222-222222222217', 'SQL', 0.45),
    ('22222222-2222-2222-2222-222222222218', 'MONGODB', 0.50),
    ('22222222-2222-2222-2222-222222222218', 'REDIS', 0.50),
    ('22222222-2222-2222-2222-222222222205', 'TESTING', 0.60),
    ('22222222-2222-2222-2222-222222222205', 'SELENIUM', 0.40),
    ('22222222-2222-2222-2222-222222222219', 'COMMUNICATION', 0.45),
    ('22222222-2222-2222-2222-222222222219', 'TEAMWORK', 0.35),
    ('22222222-2222-2222-2222-222222222219', 'PRESENTATION', 0.20)
ON CONFLICT (course_id, skill_id) DO NOTHING;

INSERT INTO skill_course_mappings (skill_id, lms_course_id, course_name, lesson_hint, level_from, level_to) VALUES
    ('SPRING_BOOT', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Lộ trình học thực chiến bổ sung kỹ năng SPRING_BOOT', 0, 80),
    ('MICROSERVICES', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Lộ trình học thực chiến bổ sung kỹ năng MICROSERVICES', 0, 80),
    ('JAVA_CORE', 'CRS-01', 'Lập trình Spring Boot nâng cao & Microservices', 'Lộ trình học thực chiến bổ sung kỹ năng JAVA_CORE', 0, 80),
    ('JAVA_CORE', 'CRS-07', 'Java Core & Lập trình Hướng đối tượng thực chiến', 'Lộ trình học thực chiến bổ sung kỹ năng JAVA_CORE', 0, 80),
    ('DESIGN_PATTERNS', 'CRS-07', 'Java Core & Lập trình Hướng đối tượng thực chiến', 'Lộ trình học thực chiến bổ sung kỹ năng DESIGN_PATTERNS', 0, 80),
    ('NODEJS', 'CRS-08', 'Xây dựng RESTful API chuẩn Enterprise với Node.js', 'Lộ trình học thực chiến bổ sung kỹ năng NODEJS', 0, 80),
    ('REST_API', 'CRS-08', 'Xây dựng RESTful API chuẩn Enterprise với Node.js', 'Lộ trình học thực chiến bổ sung kỹ năng REST_API', 0, 80),
    ('GOLANG', 'CRS-09', 'Lập trình Golang & gRPC Hiệu năng cao', 'Lộ trình học thực chiến bổ sung kỹ năng GOLANG', 0, 80),
    ('GRPC', 'CRS-09', 'Lập trình Golang & gRPC Hiệu năng cao', 'Lộ trình học thực chiến bổ sung kỹ năng GRPC', 0, 80),
    ('APACHE_KAFKA', 'CRS-10', 'Kiến trúc Hệ thống Phân tán & Apache Kafka', 'Lộ trình học thực chiến bổ sung kỹ năng APACHE_KAFKA', 0, 80),
    ('SYSTEM_DESIGN', 'CRS-10', 'Kiến trúc Hệ thống Phân tán & Apache Kafka', 'Lộ trình học thực chiến bổ sung kỹ năng SYSTEM_DESIGN', 0, 80),
    ('REACT', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Lộ trình học thực chiến bổ sung kỹ năng REACT', 0, 80),
    ('NEXTJS', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Lộ trình học thực chiến bổ sung kỹ năng NEXTJS', 0, 80),
    ('TYPESCRIPT', 'CRS-02', 'React 19 & Next.js Fullstack Architecture', 'Lộ trình học thực chiến bổ sung kỹ năng TYPESCRIPT', 0, 80),
    ('HTML_CSS', 'CRS-11', 'HTML5, CSS3 & Tailwind CSS Chuyên sâu', 'Lộ trình học thực chiến bổ sung kỹ năng HTML_CSS', 0, 80),
    ('TAILWIND_CSS', 'CRS-11', 'HTML5, CSS3 & Tailwind CSS Chuyên sâu', 'Lộ trình học thực chiến bổ sung kỹ năng TAILWIND_CSS', 0, 80),
    ('JAVASCRIPT', 'CRS-12', 'JavaScript ES6+ & Lập trình Bất đồng bộ', 'Lộ trình học thực chiến bổ sung kỹ năng JAVASCRIPT', 0, 80),
    ('TYPESCRIPT', 'CRS-12', 'JavaScript ES6+ & Lập trình Bất đồng bộ', 'Lộ trình học thực chiến bổ sung kỹ năng TYPESCRIPT', 0, 80),
    ('TYPESCRIPT', 'CRS-13', 'TypeScript Nâng cao & Design System cho Web', 'Lộ trình học thực chiến bổ sung kỹ năng TYPESCRIPT', 0, 80),
    ('REACT', 'CRS-13', 'TypeScript Nâng cao & Design System cho Web', 'Lộ trình học thực chiến bổ sung kỹ năng REACT', 0, 80),
    ('VUEJS', 'CRS-14', 'Vue 3 & Pinia State Management Hiện đại', 'Lộ trình học thực chiến bổ sung kỹ năng VUEJS', 0, 80),
    ('JAVASCRIPT', 'CRS-14', 'Vue 3 & Pinia State Management Hiện đại', 'Lộ trình học thực chiến bổ sung kỹ năng JAVASCRIPT', 0, 80),
    ('DOCKER', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Lộ trình học thực chiến bổ sung kỹ năng DOCKER', 0, 80),
    ('CI_CD', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Lộ trình học thực chiến bổ sung kỹ năng CI_CD', 0, 80),
    ('LINUX_BASH', 'CRS-04', 'DevOps cơ bản: Docker, CI/CD và Linux', 'Lộ trình học thực chiến bổ sung kỹ năng LINUX_BASH', 0, 80),
    ('KUBERNETES', 'CRS-15', 'Kubernetes Production & Helm Charts', 'Lộ trình học thực chiến bổ sung kỹ năng KUBERNETES', 0, 80),
    ('DOCKER', 'CRS-15', 'Kubernetes Production & Helm Charts', 'Lộ trình học thực chiến bổ sung kỹ năng DOCKER', 0, 80),
    ('AWS', 'CRS-16', 'AWS Cloud Architecture & Terraform IaC', 'Lộ trình học thực chiến bổ sung kỹ năng AWS', 0, 80),
    ('TERRAFORM', 'CRS-16', 'AWS Cloud Architecture & Terraform IaC', 'Lộ trình học thực chiến bổ sung kỹ năng TERRAFORM', 0, 80),
    ('SQL', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL', 'Lộ trình học thực chiến bổ sung kỹ năng SQL', 0, 80),
    ('POSTGRESQL', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL', 'Lộ trình học thực chiến bổ sung kỹ năng POSTGRESQL', 0, 80),
    ('DATABASE_OPTIMIZATION', 'CRS-03', 'Tối ưu hóa CSDL quan hệ PostgreSQL', 'Lộ trình học thực chiến bổ sung kỹ năng DATABASE_OPTIMIZATION', 0, 80),
    ('MYSQL', 'CRS-17', 'Thiết kế CSDL MySQL & Truy vấn SQL Nâng cao', 'Lộ trình học thực chiến bổ sung kỹ năng MYSQL', 0, 80),
    ('SQL', 'CRS-17', 'Thiết kế CSDL MySQL & Truy vấn SQL Nâng cao', 'Lộ trình học thực chiến bổ sung kỹ năng SQL', 0, 80),
    ('MONGODB', 'CRS-18', 'NoSQL với MongoDB & Caching tốc độ cao Redis', 'Lộ trình học thực chiến bổ sung kỹ năng MONGODB', 0, 80),
    ('REDIS', 'CRS-18', 'NoSQL với MongoDB & Caching tốc độ cao Redis', 'Lộ trình học thực chiến bổ sung kỹ năng REDIS', 0, 80),
    ('TESTING', 'CRS-05', 'Kiểm thử tự động & Chất lượng phần mềm', 'Lộ trình học thực chiến bổ sung kỹ năng TESTING', 0, 80),
    ('SELENIUM', 'CRS-05', 'Kiểm thử tự động & Chất lượng phần mềm', 'Lộ trình học thực chiến bổ sung kỹ năng SELENIUM', 0, 80),
    ('COMMUNICATION', 'CRS-19', 'Kỹ năng Giao tiếp, Làm việc nhóm & Phỏng vấn IT', 'Lộ trình học thực chiến bổ sung kỹ năng COMMUNICATION', 0, 80),
    ('TEAMWORK', 'CRS-19', 'Kỹ năng Giao tiếp, Làm việc nhóm & Phỏng vấn IT', 'Lộ trình học thực chiến bổ sung kỹ năng TEAMWORK', 0, 80),
    ('PRESENTATION', 'CRS-19', 'Kỹ năng Giao tiếp, Làm việc nhóm & Phỏng vấn IT', 'Lộ trình học thực chiến bổ sung kỹ năng PRESENTATION', 0, 80)
ON CONFLICT (skill_id, lms_course_id) DO NOTHING;

-- 5. 40 Candidate Targets & 120 Gap Results
INSERT INTO candidate_targets (user_id, target_type, position_id, job_id, chosen_at) VALUES
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '20 days'),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '19 days'),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '18 days'),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '17 days'),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '16 days'),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '15 days'),
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '14 days'),
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '13 days'),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '12 days'),
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '11 days'),
    ('84e1f7fb-48da-480c-ab2a-799f6d931982', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '10 days'),
    ('47687ff7-7211-405f-a081-230fad46f127', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '9 days'),
    ('a3692669-b304-40c2-a999-50695e5fedb6', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '20 days'),
    ('f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '19 days'),
    ('988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '18 days'),
    ('56de20bd-ad10-4cd8-a732-7d41b40b6734', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '17 days'),
    ('7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '16 days'),
    ('984682cd-5097-4e07-aea4-7f6e423a80d5', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '15 days'),
    ('0539425d-c9ea-42ad-a526-af16615ee51e', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '14 days'),
    ('4b20ea51-eba8-4087-a312-b142beefc5b7', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '13 days'),
    ('0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '12 days'),
    ('550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '11 days'),
    ('315a14b5-f83c-42bc-a038-39cf8340bf3a', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '10 days'),
    ('be569c29-d7e0-482e-a485-654f2511098e', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '9 days'),
    ('85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '20 days'),
    ('33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '19 days'),
    ('03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '18 days'),
    ('e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '17 days'),
    ('26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '16 days'),
    ('5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '15 days'),
    ('98da37df-6ea3-439a-a76b-356a87e3c39b', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '14 days'),
    ('55c98170-fe5f-49bf-af88-812dc97231fa', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '13 days'),
    ('a68f2877-ef24-461c-abbf-090bb2a7c579', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '12 days'),
    ('f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '11 days'),
    ('79518343-7d11-463f-a6ef-b199d83106da', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '10 days'),
    ('f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '9 days'),
    ('e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'POSITION', '11111111-1111-1111-1111-111111111101', NULL, NOW() - interval '20 days'),
    ('754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'POSITION', '11111111-1111-1111-1111-111111111102', NULL, NOW() - interval '19 days'),
    ('172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'POSITION', '11111111-1111-1111-1111-111111111103', NULL, NOW() - interval '18 days'),
    ('1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'POSITION', '11111111-1111-1111-1111-111111111104', NULL, NOW() - interval '17 days')
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO gap_results (id, user_id, target_type, target_id, skill_id, skill_name, required, current, gap, priority, computed_at) VALUES
    ('1c6548c0-5856-4991-a754-59c63f9110b3', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'POSITION', '11111111-1111-1111-1111-111111111101', 'JAVA_CORE', 'Java Core', 80, 55, 25, 'HIGH', NOW() - interval '5 days'),
    ('469a5572-db21-4c5b-8863-de747189ca2f', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SPRING_BOOT', 'Spring Boot', 80, 66, 14, 'MEDIUM', NOW() - interval '5 days'),
    ('d9771ef8-0946-452f-aa36-48cc21520da6', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SQL', 'SQL', 80, 77, 3, 'LOW', NOW() - interval '5 days'),
    ('5cc88c61-b6c2-4f98-b495-0672f0d8c197', '797c5663-386b-4e96-9112-6d3e414b4449', 'POSITION', '11111111-1111-1111-1111-111111111102', 'REACT', 'React', 80, 62, 18, 'MEDIUM', NOW() - interval '5 days'),
    ('0a5ec002-6caf-42e4-86f4-3ed886dd9c90', '797c5663-386b-4e96-9112-6d3e414b4449', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TYPESCRIPT', 'TypeScript', 80, 73, 7, 'LOW', NOW() - interval '5 days'),
    ('8363c21b-2ba2-4ed8-9497-a04b5eea5f8e', '797c5663-386b-4e96-9112-6d3e414b4449', 'POSITION', '11111111-1111-1111-1111-111111111102', 'JAVASCRIPT', 'JavaScript', 80, 84, 0, 'LOW', NOW() - interval '5 days'),
    ('8aa93e8d-530a-4b88-ab28-be4a2204bc43', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'POSITION', '11111111-1111-1111-1111-111111111103', 'JAVA_CORE', 'Java Core', 80, 69, 11, 'MEDIUM', NOW() - interval '5 days'),
    ('2f89d516-9298-420f-95e8-cdfe27b5fd18', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'POSITION', '11111111-1111-1111-1111-111111111103', 'SPRING_BOOT', 'Spring Boot', 80, 80, 0, 'LOW', NOW() - interval '5 days'),
    ('ae017748-7855-4c57-acd4-0d73c209789d', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'POSITION', '11111111-1111-1111-1111-111111111103', 'REACT', 'React', 80, 61, 19, 'MEDIUM', NOW() - interval '5 days'),
    ('e9c57b1b-3967-46b6-bd35-e5211afc81b4', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'POSITION', '11111111-1111-1111-1111-111111111104', 'PYTHON', 'Python', 80, 76, 4, 'LOW', NOW() - interval '5 days'),
    ('51c89e73-5180-48fa-b7c7-a9504d3326c7', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'POSITION', '11111111-1111-1111-1111-111111111104', 'MACHINE_LEARNING', 'Machine Learning', 80, 57, 23, 'HIGH', NOW() - interval '5 days'),
    ('8b123b69-0fd3-4a34-94f2-cb164df2b90f', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'POSITION', '11111111-1111-1111-1111-111111111104', 'DATA_ANALYSIS', 'Data Analysis', 80, 68, 12, 'MEDIUM', NOW() - interval '5 days'),
    ('f32ec41d-a9c5-4cef-8d22-26fe923994b5', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'POSITION', '11111111-1111-1111-1111-111111111101', 'FLUTTER', 'Flutter', 80, 83, 0, 'LOW', NOW() - interval '5 days'),
    ('fae07238-8535-4c2d-9f88-1da964d3dd01', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'POSITION', '11111111-1111-1111-1111-111111111101', 'REACT_NATIVE', 'React Native', 80, 64, 16, 'MEDIUM', NOW() - interval '5 days'),
    ('f87f5178-7373-4799-aa68-8cbf514fc2c1', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'POSITION', '11111111-1111-1111-1111-111111111101', 'TYPESCRIPT', 'TypeScript', 80, 75, 5, 'LOW', NOW() - interval '5 days'),
    ('851d002e-9c78-4550-b58b-888359371077', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TESTING', 'Testing', 80, 60, 20, 'HIGH', NOW() - interval '5 days'),
    ('8fb9cb25-8fc9-47bf-9ea3-7e1edf25ad92', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'POSITION', '11111111-1111-1111-1111-111111111102', 'SELENIUM', 'Selenium', 80, 71, 9, 'LOW', NOW() - interval '5 days'),
    ('07fbbcec-fa9c-494c-9690-33107b7a56fb', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'POSITION', '11111111-1111-1111-1111-111111111102', 'PLAYWRIGHT', 'Playwright', 80, 82, 0, 'LOW', NOW() - interval '5 days'),
    ('3beb6746-d4a2-49ff-bad8-1cc517cfe4ed', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'POSITION', '11111111-1111-1111-1111-111111111103', 'DOCKER', 'Docker', 80, 67, 13, 'MEDIUM', NOW() - interval '5 days'),
    ('ea7142ba-72f0-4085-9a54-b8b61e5111b4', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'POSITION', '11111111-1111-1111-1111-111111111103', 'KUBERNETES', 'Kubernetes', 80, 78, 2, 'LOW', NOW() - interval '5 days'),
    ('ca433c68-0ab5-4a8f-ad02-99092a68b0c4', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'POSITION', '11111111-1111-1111-1111-111111111103', 'AWS', 'AWS Cloud', 80, 59, 21, 'HIGH', NOW() - interval '5 days'),
    ('e20c616f-7fad-447f-8988-7cd9b78ef124', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'POSITION', '11111111-1111-1111-1111-111111111104', 'GOLANG', 'Golang', 80, 74, 6, 'LOW', NOW() - interval '5 days'),
    ('808192c5-9fdc-4a20-b9f5-b0df0fea10c0', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'POSITION', '11111111-1111-1111-1111-111111111104', 'POSTGRESQL', 'PostgreSQL', 80, 55, 25, 'HIGH', NOW() - interval '5 days'),
    ('2a26a027-b31e-441e-a2b4-4b945c57bc65', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'POSITION', '11111111-1111-1111-1111-111111111104', 'REDIS', 'Redis', 80, 66, 14, 'MEDIUM', NOW() - interval '5 days'),
    ('073a7d0e-97e0-4767-afc6-e37e2ded0602', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'POSITION', '11111111-1111-1111-1111-111111111101', 'JAVA_CORE', 'Java Core', 80, 81, 0, 'LOW', NOW() - interval '5 days'),
    ('922fcbed-d206-4c20-87a8-f5ddb01e23db', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SPRING_BOOT', 'Spring Boot', 80, 62, 18, 'MEDIUM', NOW() - interval '5 days'),
    ('949700c0-39c9-4e9c-ad2a-f0a6daa638c0', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SQL', 'SQL', 80, 73, 7, 'LOW', NOW() - interval '5 days'),
    ('e5a3dc77-78aa-4f13-8f8b-ad48c88538c5', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'POSITION', '11111111-1111-1111-1111-111111111102', 'REACT', 'React', 80, 58, 22, 'HIGH', NOW() - interval '5 days'),
    ('bf3abd3e-4344-46fa-b9b1-c3fb885519b0', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TYPESCRIPT', 'TypeScript', 80, 69, 11, 'MEDIUM', NOW() - interval '5 days'),
    ('5141dc0b-37b3-4ed3-9530-9e87469ca83e', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'POSITION', '11111111-1111-1111-1111-111111111102', 'JAVASCRIPT', 'JavaScript', 80, 80, 0, 'LOW', NOW() - interval '5 days'),
    ('9305b670-5b05-4bcb-92bd-318684f94fda', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'POSITION', '11111111-1111-1111-1111-111111111103', 'JAVA_CORE', 'Java Core', 80, 65, 15, 'MEDIUM', NOW() - interval '5 days'),
    ('0a781763-46e3-4bda-bd3f-ac528cd7c10a', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'POSITION', '11111111-1111-1111-1111-111111111103', 'SPRING_BOOT', 'Spring Boot', 80, 76, 4, 'LOW', NOW() - interval '5 days'),
    ('0e639f69-63ef-49e1-ad3b-32fd16144512', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'POSITION', '11111111-1111-1111-1111-111111111103', 'REACT', 'React', 80, 57, 23, 'HIGH', NOW() - interval '5 days'),
    ('282d4c7d-0ef4-411d-8aaa-6648555e802f', '47687ff7-7211-405f-a081-230fad46f127', 'POSITION', '11111111-1111-1111-1111-111111111104', 'PYTHON', 'Python', 80, 72, 8, 'LOW', NOW() - interval '5 days'),
    ('c37fe1f3-f0b2-4d21-bcb5-5f94397ae1c1', '47687ff7-7211-405f-a081-230fad46f127', 'POSITION', '11111111-1111-1111-1111-111111111104', 'MACHINE_LEARNING', 'Machine Learning', 80, 83, 0, 'LOW', NOW() - interval '5 days'),
    ('cf9da40a-2350-43f7-b1e6-0565781ae414', '47687ff7-7211-405f-a081-230fad46f127', 'POSITION', '11111111-1111-1111-1111-111111111104', 'DATA_ANALYSIS', 'Data Analysis', 80, 64, 16, 'MEDIUM', NOW() - interval '5 days'),
    ('b4b8f65b-0fa2-4dc0-9199-0474f6ab76c5', 'a3692669-b304-40c2-a999-50695e5fedb6', 'POSITION', '11111111-1111-1111-1111-111111111101', 'FLUTTER', 'Flutter', 80, 79, 1, 'LOW', NOW() - interval '5 days'),
    ('ef7664c4-c301-4869-a1b9-5586a3ad4615', 'a3692669-b304-40c2-a999-50695e5fedb6', 'POSITION', '11111111-1111-1111-1111-111111111101', 'REACT_NATIVE', 'React Native', 80, 60, 20, 'HIGH', NOW() - interval '5 days'),
    ('6db36181-c95e-460f-8efe-360bd84bd0e2', 'a3692669-b304-40c2-a999-50695e5fedb6', 'POSITION', '11111111-1111-1111-1111-111111111101', 'TYPESCRIPT', 'TypeScript', 80, 71, 9, 'LOW', NOW() - interval '5 days'),
    ('f75dae0a-daff-4849-a762-7a1f3e8b0c88', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TESTING', 'Testing', 80, 56, 24, 'HIGH', NOW() - interval '5 days'),
    ('a9ec726b-94a2-48da-bafd-2de021d308db', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'SELENIUM', 'Selenium', 80, 67, 13, 'MEDIUM', NOW() - interval '5 days'),
    ('e74faca7-e35c-4e6f-9d73-609165fa3901', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'PLAYWRIGHT', 'Playwright', 80, 78, 2, 'LOW', NOW() - interval '5 days'),
    ('e5498e43-4530-4567-a547-60e45c956c33', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'POSITION', '11111111-1111-1111-1111-111111111103', 'DOCKER', 'Docker', 80, 63, 17, 'MEDIUM', NOW() - interval '5 days'),
    ('91615d28-3078-4071-a7b1-025ad9230b40', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'POSITION', '11111111-1111-1111-1111-111111111103', 'KUBERNETES', 'Kubernetes', 80, 74, 6, 'LOW', NOW() - interval '5 days'),
    ('812f3f89-756a-4b98-8393-08f893ce1993', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'POSITION', '11111111-1111-1111-1111-111111111103', 'AWS', 'AWS Cloud', 80, 55, 25, 'HIGH', NOW() - interval '5 days'),
    ('842355ff-8986-4c65-a11e-82b53a9b6c8b', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'POSITION', '11111111-1111-1111-1111-111111111104', 'GOLANG', 'Golang', 80, 70, 10, 'MEDIUM', NOW() - interval '5 days'),
    ('0b59e08f-8f99-4312-9ba8-6bd0219b0a06', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'POSITION', '11111111-1111-1111-1111-111111111104', 'POSTGRESQL', 'PostgreSQL', 80, 81, 0, 'LOW', NOW() - interval '5 days'),
    ('dc5f507e-0bb0-472e-b848-df5914888359', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'POSITION', '11111111-1111-1111-1111-111111111104', 'REDIS', 'Redis', 80, 62, 18, 'MEDIUM', NOW() - interval '5 days'),
    ('aed2fe38-e276-478a-8c92-a382882ec2ab', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'POSITION', '11111111-1111-1111-1111-111111111101', 'JAVA_CORE', 'Java Core', 80, 77, 3, 'LOW', NOW() - interval '5 days'),
    ('8e23af4e-f362-4ef7-b86d-fcc4b5bf343b', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SPRING_BOOT', 'Spring Boot', 80, 58, 22, 'HIGH', NOW() - interval '5 days'),
    ('2b43b771-1b78-4f4b-87f6-469ec6391e33', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SQL', 'SQL', 80, 69, 11, 'MEDIUM', NOW() - interval '5 days'),
    ('9e4dfcb5-9e9b-4f87-8438-c5e62b762db1', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'REACT', 'React', 80, 84, 0, 'LOW', NOW() - interval '5 days'),
    ('99b7c63c-e407-4a69-9e15-4196a0d34133', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TYPESCRIPT', 'TypeScript', 80, 65, 15, 'MEDIUM', NOW() - interval '5 days'),
    ('d4f0fc99-c3b2-4919-9e16-7d9ad1710f35', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'JAVASCRIPT', 'JavaScript', 80, 76, 4, 'LOW', NOW() - interval '5 days'),
    ('ca70b1fc-a54c-4659-bb0b-82816956e01c', '0539425d-c9ea-42ad-a526-af16615ee51e', 'POSITION', '11111111-1111-1111-1111-111111111103', 'JAVA_CORE', 'Java Core', 80, 61, 19, 'MEDIUM', NOW() - interval '5 days'),
    ('aa316a2b-26b4-4108-a4b3-9be241984e1c', '0539425d-c9ea-42ad-a526-af16615ee51e', 'POSITION', '11111111-1111-1111-1111-111111111103', 'SPRING_BOOT', 'Spring Boot', 80, 72, 8, 'LOW', NOW() - interval '5 days'),
    ('1c26c8c2-79dc-4e3c-8ae7-a5b044bc4a1f', '0539425d-c9ea-42ad-a526-af16615ee51e', 'POSITION', '11111111-1111-1111-1111-111111111103', 'REACT', 'React', 80, 83, 0, 'LOW', NOW() - interval '5 days'),
    ('854a6ed7-243c-4d0e-8f5e-e8c7a14e6e10', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'POSITION', '11111111-1111-1111-1111-111111111104', 'PYTHON', 'Python', 80, 68, 12, 'MEDIUM', NOW() - interval '5 days'),
    ('50fea642-31ad-4ef7-8ef9-599972f57b3f', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'POSITION', '11111111-1111-1111-1111-111111111104', 'MACHINE_LEARNING', 'Machine Learning', 80, 79, 1, 'LOW', NOW() - interval '5 days'),
    ('9a617012-5d75-4851-945f-fba3f30ec4da', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'POSITION', '11111111-1111-1111-1111-111111111104', 'DATA_ANALYSIS', 'Data Analysis', 80, 60, 20, 'HIGH', NOW() - interval '5 days'),
    ('9bf379d9-fc99-4cfa-81ae-0007612a3740', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'POSITION', '11111111-1111-1111-1111-111111111101', 'FLUTTER', 'Flutter', 80, 75, 5, 'LOW', NOW() - interval '5 days'),
    ('b87a609d-cf62-4479-b9d9-932e91fe69eb', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'POSITION', '11111111-1111-1111-1111-111111111101', 'REACT_NATIVE', 'React Native', 80, 56, 24, 'HIGH', NOW() - interval '5 days'),
    ('04b45c53-978a-40ce-9326-87e155348eac', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'POSITION', '11111111-1111-1111-1111-111111111101', 'TYPESCRIPT', 'TypeScript', 80, 67, 13, 'MEDIUM', NOW() - interval '5 days'),
    ('2be6b617-8f22-494f-b0fd-39c214c006de', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TESTING', 'Testing', 80, 82, 0, 'LOW', NOW() - interval '5 days'),
    ('62dad5ce-a292-4137-888e-423c56772c7a', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'POSITION', '11111111-1111-1111-1111-111111111102', 'SELENIUM', 'Selenium', 80, 63, 17, 'MEDIUM', NOW() - interval '5 days'),
    ('8c85542f-6617-48d2-b88a-809be916dd0d', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'POSITION', '11111111-1111-1111-1111-111111111102', 'PLAYWRIGHT', 'Playwright', 80, 74, 6, 'LOW', NOW() - interval '5 days'),
    ('cdc74dd1-f968-429f-8088-b4fd192b81a9', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'POSITION', '11111111-1111-1111-1111-111111111103', 'DOCKER', 'Docker', 80, 59, 21, 'HIGH', NOW() - interval '5 days'),
    ('b2685cc4-cb3a-46a9-822b-9654e1dbe02e', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'POSITION', '11111111-1111-1111-1111-111111111103', 'KUBERNETES', 'Kubernetes', 80, 70, 10, 'MEDIUM', NOW() - interval '5 days'),
    ('693f3506-5250-484c-b7ca-b70cd7958247', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'POSITION', '11111111-1111-1111-1111-111111111103', 'AWS', 'AWS Cloud', 80, 81, 0, 'LOW', NOW() - interval '5 days'),
    ('1f430c82-e6c9-4fbf-b708-684df2b1a411', 'be569c29-d7e0-482e-a485-654f2511098e', 'POSITION', '11111111-1111-1111-1111-111111111104', 'GOLANG', 'Golang', 80, 66, 14, 'MEDIUM', NOW() - interval '5 days'),
    ('2e646f3a-ffe2-4567-acac-81de107bc856', 'be569c29-d7e0-482e-a485-654f2511098e', 'POSITION', '11111111-1111-1111-1111-111111111104', 'POSTGRESQL', 'PostgreSQL', 80, 77, 3, 'LOW', NOW() - interval '5 days'),
    ('7f9638be-489e-4905-ac23-32a2a59fb372', 'be569c29-d7e0-482e-a485-654f2511098e', 'POSITION', '11111111-1111-1111-1111-111111111104', 'REDIS', 'Redis', 80, 58, 22, 'HIGH', NOW() - interval '5 days'),
    ('efd0f6c1-c014-4224-b9c4-1ea1c6cb6706', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'POSITION', '11111111-1111-1111-1111-111111111101', 'JAVA_CORE', 'Java Core', 80, 73, 7, 'LOW', NOW() - interval '5 days'),
    ('3fb722ad-9e2a-435a-8e89-80bbef5de672', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SPRING_BOOT', 'Spring Boot', 80, 84, 0, 'LOW', NOW() - interval '5 days'),
    ('98c303ed-08cc-4cb0-8503-4c2abdaee483', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SQL', 'SQL', 80, 65, 15, 'MEDIUM', NOW() - interval '5 days'),
    ('1c95c277-1cdc-40a9-8d0c-110d60c4f25e', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'POSITION', '11111111-1111-1111-1111-111111111102', 'REACT', 'React', 80, 80, 0, 'LOW', NOW() - interval '5 days'),
    ('b08acf42-d172-4f32-8d1c-1c1386c8370d', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TYPESCRIPT', 'TypeScript', 80, 61, 19, 'MEDIUM', NOW() - interval '5 days'),
    ('39fb2cfd-3d6d-4cfd-a4b5-af840987b27e', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'POSITION', '11111111-1111-1111-1111-111111111102', 'JAVASCRIPT', 'JavaScript', 80, 72, 8, 'LOW', NOW() - interval '5 days'),
    ('a94a6ee1-46a4-45a4-8020-a11d8d6cf368', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'POSITION', '11111111-1111-1111-1111-111111111103', 'JAVA_CORE', 'Java Core', 80, 57, 23, 'HIGH', NOW() - interval '5 days'),
    ('f6fc1bd0-fbab-4bf1-b290-5f28126b7285', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'POSITION', '11111111-1111-1111-1111-111111111103', 'SPRING_BOOT', 'Spring Boot', 80, 68, 12, 'MEDIUM', NOW() - interval '5 days'),
    ('4da5a8e3-edfe-4afb-876e-36f8ce0187b4', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'POSITION', '11111111-1111-1111-1111-111111111103', 'REACT', 'React', 80, 79, 1, 'LOW', NOW() - interval '5 days'),
    ('d8073ab5-c51e-452e-ad8c-c340845b50a5', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'POSITION', '11111111-1111-1111-1111-111111111104', 'PYTHON', 'Python', 80, 64, 16, 'MEDIUM', NOW() - interval '5 days'),
    ('e62d1ef2-c427-43f9-a204-37cfdb47a997', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'POSITION', '11111111-1111-1111-1111-111111111104', 'MACHINE_LEARNING', 'Machine Learning', 80, 75, 5, 'LOW', NOW() - interval '5 days'),
    ('af9b3fd4-27a1-42c8-a9c9-d565d6947e66', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'POSITION', '11111111-1111-1111-1111-111111111104', 'DATA_ANALYSIS', 'Data Analysis', 80, 56, 24, 'HIGH', NOW() - interval '5 days'),
    ('74b9da56-1615-475c-b898-1d6641f54449', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'POSITION', '11111111-1111-1111-1111-111111111101', 'FLUTTER', 'Flutter', 80, 71, 9, 'LOW', NOW() - interval '5 days'),
    ('b7ecebdf-ae30-494b-8b09-d0807ab2cd1a', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'POSITION', '11111111-1111-1111-1111-111111111101', 'REACT_NATIVE', 'React Native', 80, 82, 0, 'LOW', NOW() - interval '5 days'),
    ('99dda2d1-a55c-4c79-b6a0-f9c47cee8a57', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'POSITION', '11111111-1111-1111-1111-111111111101', 'TYPESCRIPT', 'TypeScript', 80, 63, 17, 'MEDIUM', NOW() - interval '5 days'),
    ('66aacfa8-2d98-4de6-909b-4979707b3a66', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TESTING', 'Testing', 80, 78, 2, 'LOW', NOW() - interval '5 days'),
    ('b0ea23e0-7f08-46c0-b461-e19aade4432b', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'POSITION', '11111111-1111-1111-1111-111111111102', 'SELENIUM', 'Selenium', 80, 59, 21, 'HIGH', NOW() - interval '5 days'),
    ('7f22e2bb-454f-463d-8707-85c5727b5bc4', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'POSITION', '11111111-1111-1111-1111-111111111102', 'PLAYWRIGHT', 'Playwright', 80, 70, 10, 'MEDIUM', NOW() - interval '5 days'),
    ('c94d73f9-4dd8-42ff-a2dd-e5671dcc3f8d', '98da37df-6ea3-439a-a76b-356a87e3c39b', 'POSITION', '11111111-1111-1111-1111-111111111103', 'DOCKER', 'Docker', 80, 55, 25, 'HIGH', NOW() - interval '5 days'),
    ('87fa0305-aa7c-48d8-b997-8e60217eae1b', '98da37df-6ea3-439a-a76b-356a87e3c39b', 'POSITION', '11111111-1111-1111-1111-111111111103', 'KUBERNETES', 'Kubernetes', 80, 66, 14, 'MEDIUM', NOW() - interval '5 days'),
    ('397667f6-f8c6-4ddb-9fe5-b899542c9136', '98da37df-6ea3-439a-a76b-356a87e3c39b', 'POSITION', '11111111-1111-1111-1111-111111111103', 'AWS', 'AWS Cloud', 80, 77, 3, 'LOW', NOW() - interval '5 days'),
    ('6a723ca2-5b8b-4a56-9fd3-713e7e0629f6', '55c98170-fe5f-49bf-af88-812dc97231fa', 'POSITION', '11111111-1111-1111-1111-111111111104', 'GOLANG', 'Golang', 80, 62, 18, 'MEDIUM', NOW() - interval '5 days'),
    ('e94a12b9-38fa-49cb-9725-fce202a41f92', '55c98170-fe5f-49bf-af88-812dc97231fa', 'POSITION', '11111111-1111-1111-1111-111111111104', 'POSTGRESQL', 'PostgreSQL', 80, 73, 7, 'LOW', NOW() - interval '5 days'),
    ('f1386137-31d5-4c08-bb53-1be5f4493376', '55c98170-fe5f-49bf-af88-812dc97231fa', 'POSITION', '11111111-1111-1111-1111-111111111104', 'REDIS', 'Redis', 80, 84, 0, 'LOW', NOW() - interval '5 days'),
    ('44d795f1-dfea-4500-9836-674b29bf1000', 'a68f2877-ef24-461c-abbf-090bb2a7c579', 'POSITION', '11111111-1111-1111-1111-111111111101', 'JAVA_CORE', 'Java Core', 80, 69, 11, 'MEDIUM', NOW() - interval '5 days'),
    ('44238f8c-0d02-4785-961d-b5fd9f0674af', 'a68f2877-ef24-461c-abbf-090bb2a7c579', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SPRING_BOOT', 'Spring Boot', 80, 80, 0, 'LOW', NOW() - interval '5 days'),
    ('0d33fc9b-3208-4c3c-8bab-aa141375a5ad', 'a68f2877-ef24-461c-abbf-090bb2a7c579', 'POSITION', '11111111-1111-1111-1111-111111111101', 'SQL', 'SQL', 80, 61, 19, 'MEDIUM', NOW() - interval '5 days'),
    ('73539070-ed30-4143-b116-6b03c890ea9f', 'f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'POSITION', '11111111-1111-1111-1111-111111111102', 'REACT', 'React', 80, 76, 4, 'LOW', NOW() - interval '5 days'),
    ('e6de8486-6114-4987-a2b7-cab3d786dfab', 'f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TYPESCRIPT', 'TypeScript', 80, 57, 23, 'HIGH', NOW() - interval '5 days'),
    ('7618b89f-9737-46cc-aa7e-9c12e4daedd2', 'f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'POSITION', '11111111-1111-1111-1111-111111111102', 'JAVASCRIPT', 'JavaScript', 80, 68, 12, 'MEDIUM', NOW() - interval '5 days'),
    ('23eb73f7-46b1-40bd-b142-47d9109d010b', '79518343-7d11-463f-a6ef-b199d83106da', 'POSITION', '11111111-1111-1111-1111-111111111103', 'JAVA_CORE', 'Java Core', 80, 83, 0, 'LOW', NOW() - interval '5 days'),
    ('7a481f15-9bb9-45bc-a94b-2d948a081d64', '79518343-7d11-463f-a6ef-b199d83106da', 'POSITION', '11111111-1111-1111-1111-111111111103', 'SPRING_BOOT', 'Spring Boot', 80, 64, 16, 'MEDIUM', NOW() - interval '5 days'),
    ('ababa51a-5316-4327-877a-2e8672e3be5a', '79518343-7d11-463f-a6ef-b199d83106da', 'POSITION', '11111111-1111-1111-1111-111111111103', 'REACT', 'React', 80, 75, 5, 'LOW', NOW() - interval '5 days'),
    ('2ddb0f91-384a-4b50-ab1c-9af61a2d2302', 'f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'POSITION', '11111111-1111-1111-1111-111111111104', 'PYTHON', 'Python', 80, 60, 20, 'HIGH', NOW() - interval '5 days'),
    ('1d1ca596-bf5b-478d-a38a-2116b5aff0af', 'f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'POSITION', '11111111-1111-1111-1111-111111111104', 'MACHINE_LEARNING', 'Machine Learning', 80, 71, 9, 'LOW', NOW() - interval '5 days'),
    ('80ed8552-ca7a-4519-87d5-84b04e3b9c71', 'f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'POSITION', '11111111-1111-1111-1111-111111111104', 'DATA_ANALYSIS', 'Data Analysis', 80, 82, 0, 'LOW', NOW() - interval '5 days'),
    ('c2b0811f-ca18-484e-b4b3-da9a03949884', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'POSITION', '11111111-1111-1111-1111-111111111101', 'FLUTTER', 'Flutter', 80, 67, 13, 'MEDIUM', NOW() - interval '5 days'),
    ('ee734875-2070-403e-b1ec-8d1098720e60', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'POSITION', '11111111-1111-1111-1111-111111111101', 'REACT_NATIVE', 'React Native', 80, 78, 2, 'LOW', NOW() - interval '5 days'),
    ('57804052-6921-4c97-abc3-3c1ce9628fb1', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'POSITION', '11111111-1111-1111-1111-111111111101', 'TYPESCRIPT', 'TypeScript', 80, 59, 21, 'HIGH', NOW() - interval '5 days'),
    ('00e31bcf-de5c-4981-bb85-ee7fe1f4774f', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'TESTING', 'Testing', 80, 74, 6, 'LOW', NOW() - interval '5 days'),
    ('421a5e0b-9010-4a9a-bd65-23f4a43af68d', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'SELENIUM', 'Selenium', 80, 55, 25, 'HIGH', NOW() - interval '5 days'),
    ('4d1de702-d775-4b0e-a2e4-fc2a9281655d', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'POSITION', '11111111-1111-1111-1111-111111111102', 'PLAYWRIGHT', 'Playwright', 80, 66, 14, 'MEDIUM', NOW() - interval '5 days'),
    ('7c2ff074-f627-4573-992d-41f7780edabc', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'POSITION', '11111111-1111-1111-1111-111111111103', 'DOCKER', 'Docker', 80, 81, 0, 'LOW', NOW() - interval '5 days'),
    ('548bd034-eb3e-4bba-90c8-01d813bed415', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'POSITION', '11111111-1111-1111-1111-111111111103', 'KUBERNETES', 'Kubernetes', 80, 62, 18, 'MEDIUM', NOW() - interval '5 days'),
    ('dfbc65b5-e4c1-42b9-848e-0690200af4b6', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'POSITION', '11111111-1111-1111-1111-111111111103', 'AWS', 'AWS Cloud', 80, 73, 7, 'LOW', NOW() - interval '5 days'),
    ('02ab58e4-dbb8-4683-8bd1-e300c7ab6454', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'POSITION', '11111111-1111-1111-1111-111111111104', 'GOLANG', 'Golang', 80, 58, 22, 'HIGH', NOW() - interval '5 days'),
    ('f341894f-1e56-44e8-a51e-f63820c4b437', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'POSITION', '11111111-1111-1111-1111-111111111104', 'POSTGRESQL', 'PostgreSQL', 80, 69, 11, 'MEDIUM', NOW() - interval '5 days'),
    ('7b0f1704-e9a8-4ed8-adb6-02291b57bcec', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'POSITION', '11111111-1111-1111-1111-111111111104', 'REDIS', 'Redis', 80, 80, 0, 'LOW', NOW() - interval '5 days')
ON CONFLICT (id) DO NOTHING;

-- 6. 68 Enrollments & 176 Learning Progress
INSERT INTO enrollments (id, user_id, lms_course_id, skill_id, status, progress, score, enrolled_at, completed_at) VALUES
    ('8f9cf5ac-0e9a-46cc-ba22-8a4cbfbe19ae', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'CRS-01', 'SPRING_BOOT', 'COMPLETED', 100.00, 80.00, NOW() - interval '25 days', NOW() - interval '1 days'),
    ('1bc3344f-4f1f-4605-b25d-effc6312c3b8', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'CRS-02', 'REACT', 'IN_PROGRESS', 35.00, NULL, NOW() - interval '25 days', NULL),
    ('f8e883fa-a677-429d-8bb2-5f6837ab9af9', '797c5663-386b-4e96-9112-6d3e414b4449', 'CRS-07', 'JAVA_CORE', 'IN_PROGRESS', 48.00, NULL, NOW() - interval '24 days', NULL),
    ('fc75aa3f-70d3-4693-92fe-ad3ee4b8fd46', '797c5663-386b-4e96-9112-6d3e414b4449', 'CRS-11', 'HTML_CSS', 'ENROLLED', 0.00, NULL, NOW() - interval '24 days', NULL),
    ('50fbfd9a-42cd-41cf-8b4b-0331964925d9', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'CRS-08', 'NODEJS', 'ENROLLED', 0.00, NULL, NOW() - interval '23 days', NULL),
    ('6fa5f959-e58a-4e25-a028-c2d0e5c006ce', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'CRS-12', 'JAVASCRIPT', 'IN_PROGRESS', 61.00, NULL, NOW() - interval '23 days', NULL),
    ('88721941-7dd1-4242-8923-9c16b957f067', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'CRS-09', 'GOLANG', 'IN_PROGRESS', 74.00, NULL, NOW() - interval '22 days', NULL),
    ('59c542c8-2cb4-4028-b2fb-74eefffd4b79', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'CRS-13', 'TYPESCRIPT', 'COMPLETED', 100.00, 83.00, NOW() - interval '22 days', NOW() - interval '4 days'),
    ('7777d07c-bc74-43f8-98f3-95b837f15494', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'CRS-10', 'APACHE_KAFKA', 'COMPLETED', 100.00, 84.00, NOW() - interval '21 days', NOW() - interval '5 days'),
    ('7bbd698f-d2a0-47ce-9081-bf6b927f2c6e', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'CRS-14', 'VUEJS', 'FAILED', 45.00, 48.00, NOW() - interval '21 days', NULL),
    ('1bc901eb-fbab-4842-b770-ca4fd5f0c221', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'CRS-02', 'REACT', 'FAILED', 45.00, 48.00, NOW() - interval '20 days', NULL),
    ('76f7577b-a5ea-4b94-a2a2-e2683f813ed9', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'CRS-04', 'DOCKER', 'COMPLETED', 100.00, 85.00, NOW() - interval '20 days', NOW() - interval '6 days'),
    ('e8a606ed-3193-4a98-854f-cc7bd798eab3', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'CRS-11', 'HTML_CSS', 'COMPLETED', 100.00, 86.00, NOW() - interval '19 days', NOW() - interval '7 days'),
    ('96bf5dc8-ba62-48c3-a021-95406e055127', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'CRS-15', 'KUBERNETES', 'IN_PROGRESS', 58.00, NULL, NOW() - interval '19 days', NULL),
    ('7023c59f-9611-49e5-938e-63a9f470ed16', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'CRS-12', 'JAVASCRIPT', 'IN_PROGRESS', 71.00, NULL, NOW() - interval '18 days', NULL),
    ('d457ab3b-6625-4d7f-ae95-ae495fb74144', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'CRS-16', 'AWS', 'ENROLLED', 0.00, NULL, NOW() - interval '18 days', NULL),
    ('c5e54879-49ad-497b-8096-8932113142f0', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'CRS-13', 'TYPESCRIPT', 'ENROLLED', 0.00, NULL, NOW() - interval '17 days', NULL),
    ('796e2691-4715-47dc-8fc8-959700650de0', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'CRS-03', 'SQL', 'IN_PROGRESS', 84.00, NULL, NOW() - interval '17 days', NULL),
    ('857451f4-8e96-4be6-b74e-f75a2193767f', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'CRS-14', 'VUEJS', 'IN_PROGRESS', 42.00, NULL, NOW() - interval '16 days', NULL),
    ('41ebdf88-c535-420a-8f3c-fec3190e743c', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'CRS-17', 'MYSQL', 'COMPLETED', 100.00, 89.00, NOW() - interval '16 days', NOW() - interval '10 days'),
    ('e3971adc-840b-4b62-8f67-e87c1d2cbf12', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'CRS-04', 'DOCKER', 'COMPLETED', 100.00, 90.00, NOW() - interval '15 days', NOW() - interval '1 days'),
    ('f8f62590-f518-4863-91f8-6f594157efe8', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'CRS-18', 'MONGODB', 'FAILED', 45.00, 48.00, NOW() - interval '15 days', NULL),
    ('871944f7-35c7-4223-bdef-11ff606bc345', '47687ff7-7211-405f-a081-230fad46f127', 'CRS-15', 'KUBERNETES', 'FAILED', 45.00, 48.00, NOW() - interval '14 days', NULL),
    ('eba2e097-f2d6-4815-a7c0-d71c14999a64', '47687ff7-7211-405f-a081-230fad46f127', 'CRS-05', 'TESTING', 'COMPLETED', 100.00, 91.00, NOW() - interval '14 days', NOW() - interval '2 days'),
    ('69b8875a-c57e-473d-84ff-a1ec031dfb97', 'a3692669-b304-40c2-a999-50695e5fedb6', 'CRS-16', 'AWS', 'COMPLETED', 100.00, 92.00, NOW() - interval '13 days', NOW() - interval '3 days'),
    ('9f933fb7-a59d-4191-9f46-4b1ca3b22711', 'a3692669-b304-40c2-a999-50695e5fedb6', 'CRS-19', 'COMMUNICATION', 'IN_PROGRESS', 81.00, NULL, NOW() - interval '13 days', NULL),
    ('d8e0f151-65bf-4bf2-a59f-3ebecc6ca803', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'CRS-03', 'SQL', 'IN_PROGRESS', 39.00, NULL, NOW() - interval '12 days', NULL),
    ('7e616969-63d7-4433-93b3-8327a62c4568', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'CRS-01', 'SPRING_BOOT', 'ENROLLED', 0.00, NULL, NOW() - interval '12 days', NULL),
    ('a3870f7b-9c02-4e14-8316-f369ec6279db', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'CRS-17', 'MYSQL', 'ENROLLED', 0.00, NULL, NOW() - interval '11 days', NULL),
    ('3ce0abed-1565-4920-a6af-61bfa469edc8', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'CRS-07', 'JAVA_CORE', 'IN_PROGRESS', 52.00, NULL, NOW() - interval '11 days', NULL),
    ('1f4061ae-989d-4373-9d6d-c8fd57a6234d', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'CRS-18', 'MONGODB', 'IN_PROGRESS', 65.00, NULL, NOW() - interval '25 days', NULL),
    ('fc442f61-d0d5-4195-993d-048914612875', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'CRS-08', 'NODEJS', 'COMPLETED', 100.00, 95.00, NOW() - interval '25 days', NOW() - interval '6 days'),
    ('852193a6-4517-4869-83de-76bbbe610a20', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'CRS-05', 'TESTING', 'COMPLETED', 100.00, 96.00, NOW() - interval '24 days', NOW() - interval '7 days'),
    ('50b4ac3e-d4a7-4386-ad73-53c0884add3a', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'CRS-09', 'GOLANG', 'FAILED', 45.00, 48.00, NOW() - interval '24 days', NULL),
    ('88c832f6-d0b3-47dc-b8af-1d55207fdd47', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'CRS-19', 'COMMUNICATION', 'FAILED', 45.00, 48.00, NOW() - interval '23 days', NULL),
    ('4fcb2dde-fc91-41f5-a4a3-57f09de985b3', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'CRS-10', 'APACHE_KAFKA', 'COMPLETED', 100.00, 97.00, NOW() - interval '23 days', NOW() - interval '8 days'),
    ('55b321c6-6868-40a2-a251-a9efc5c0ca97', '0539425d-c9ea-42ad-a526-af16615ee51e', 'CRS-01', 'SPRING_BOOT', 'COMPLETED', 100.00, 80.00, NOW() - interval '22 days', NOW() - interval '9 days'),
    ('73ea1a1e-693b-4ca2-b664-3611500ce61f', '0539425d-c9ea-42ad-a526-af16615ee51e', 'CRS-02', 'REACT', 'IN_PROGRESS', 49.00, NULL, NOW() - interval '22 days', NULL),
    ('7675c702-c767-4ea8-9d2a-8f15510651e7', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'CRS-07', 'JAVA_CORE', 'IN_PROGRESS', 62.00, NULL, NOW() - interval '21 days', NULL),
    ('d126be9a-2ebd-4f95-9bae-ded93d086305', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'CRS-11', 'HTML_CSS', 'ENROLLED', 0.00, NULL, NOW() - interval '21 days', NULL),
    ('88317c4b-b932-4504-8efd-a9edbccf6274', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'CRS-08', 'NODEJS', 'ENROLLED', 0.00, NULL, NOW() - interval '20 days', NULL),
    ('b781ae52-ab27-4cbd-9339-b4309805da21', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'CRS-12', 'JAVASCRIPT', 'IN_PROGRESS', 75.00, NULL, NOW() - interval '20 days', NULL),
    ('c1fb6a1a-8865-41ab-9671-0fbf3fb9eda0', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'CRS-09', 'GOLANG', 'IN_PROGRESS', 88.00, NULL, NOW() - interval '19 days', NULL),
    ('de86c58e-e7d3-45c4-9ccb-a238d1c4d1c8', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'CRS-13', 'TYPESCRIPT', 'COMPLETED', 100.00, 83.00, NOW() - interval '19 days', NOW() - interval '2 days'),
    ('c3c286a8-e7db-4292-b8e4-c2e627dd7680', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'CRS-10', 'APACHE_KAFKA', 'COMPLETED', 100.00, 84.00, NOW() - interval '18 days', NOW() - interval '3 days'),
    ('2d42b4e1-583a-4c6a-b0b7-3fa94f97b902', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'CRS-14', 'VUEJS', 'FAILED', 45.00, 48.00, NOW() - interval '18 days', NULL),
    ('44417351-68d8-47e8-960d-07034b329cc0', 'be569c29-d7e0-482e-a485-654f2511098e', 'CRS-02', 'REACT', 'FAILED', 45.00, 48.00, NOW() - interval '17 days', NULL),
    ('92512d12-2457-4793-aca9-22feceda949a', 'be569c29-d7e0-482e-a485-654f2511098e', 'CRS-04', 'DOCKER', 'COMPLETED', 100.00, 85.00, NOW() - interval '17 days', NOW() - interval '4 days'),
    ('85234302-35bd-4d8a-b85d-2ac4a567210a', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'CRS-11', 'HTML_CSS', 'COMPLETED', 100.00, 86.00, NOW() - interval '16 days', NOW() - interval '5 days'),
    ('4580c63e-94b8-4b13-80a8-58d01d076495', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'CRS-15', 'KUBERNETES', 'IN_PROGRESS', 72.00, NULL, NOW() - interval '16 days', NULL),
    ('d1695051-586e-4e1f-a275-dde5af8608ee', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'CRS-12', 'JAVASCRIPT', 'IN_PROGRESS', 85.00, NULL, NOW() - interval '15 days', NULL),
    ('b1b728c9-569c-43ee-8dba-c737c336a726', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'CRS-16', 'AWS', 'ENROLLED', 0.00, NULL, NOW() - interval '15 days', NULL),
    ('7a7c93c0-a6d7-4e72-be5d-18f8d37a6dd2', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'CRS-13', 'TYPESCRIPT', 'ENROLLED', 0.00, NULL, NOW() - interval '14 days', NULL),
    ('94b646d2-1991-48be-a199-f007ce2f880d', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'CRS-03', 'SQL', 'IN_PROGRESS', 43.00, NULL, NOW() - interval '14 days', NULL),
    ('278a7c7e-3792-40a7-a681-e4138ac75f9e', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'CRS-14', 'VUEJS', 'IN_PROGRESS', 56.00, NULL, NOW() - interval '13 days', NULL),
    ('00cb8278-b456-4808-84f9-52b8e70efe65', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'CRS-17', 'MYSQL', 'COMPLETED', 100.00, 89.00, NOW() - interval '13 days', NOW() - interval '8 days'),
    ('344dd3a6-67bd-4e22-9a51-f7173e26415e', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'CRS-04', 'DOCKER', 'COMPLETED', 100.00, 90.00, NOW() - interval '12 days', NOW() - interval '9 days'),
    ('15e0592a-7870-486d-82e1-5832a1bcd3e5', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'CRS-15', 'KUBERNETES', 'FAILED', 45.00, 48.00, NOW() - interval '11 days', NULL),
    ('ff33c60a-2dff-4f9f-8a1c-280f672f2310', '98da37df-6ea3-439a-a76b-356a87e3c39b', 'CRS-16', 'AWS', 'COMPLETED', 100.00, 92.00, NOW() - interval '25 days', NOW() - interval '1 days'),
    ('672c060f-3104-4215-ad0a-56761c466bac', '55c98170-fe5f-49bf-af88-812dc97231fa', 'CRS-03', 'SQL', 'IN_PROGRESS', 53.00, NULL, NOW() - interval '24 days', NULL),
    ('9e4ba31d-7f76-4208-a583-fd2acfb71abf', 'a68f2877-ef24-461c-abbf-090bb2a7c579', 'CRS-17', 'MYSQL', 'ENROLLED', 0.00, NULL, NOW() - interval '23 days', NULL),
    ('0c059763-2d55-4714-995c-b2732557bb2e', 'f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'CRS-18', 'MONGODB', 'IN_PROGRESS', 79.00, NULL, NOW() - interval '22 days', NULL),
    ('c43451c3-e782-4c35-adce-9bb00abbb486', '79518343-7d11-463f-a6ef-b199d83106da', 'CRS-05', 'TESTING', 'COMPLETED', 100.00, 96.00, NOW() - interval '21 days', NOW() - interval '5 days'),
    ('85ca09c7-1a7f-4306-8342-4bcc2571f2f4', 'f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'CRS-19', 'COMMUNICATION', 'FAILED', 45.00, 48.00, NOW() - interval '20 days', NULL),
    ('dfcb07db-5d83-43b8-a58b-74e506aeede1', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'CRS-01', 'SPRING_BOOT', 'COMPLETED', 100.00, 80.00, NOW() - interval '19 days', NOW() - interval '7 days'),
    ('f135c677-3145-43a2-86fd-eebc4762de18', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'CRS-07', 'JAVA_CORE', 'IN_PROGRESS', 76.00, NULL, NOW() - interval '18 days', NULL),
    ('b8bd9c66-a14f-4546-8462-ae9d8f2aedd6', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'CRS-08', 'NODEJS', 'ENROLLED', 0.00, NULL, NOW() - interval '17 days', NULL),
    ('3ca13e2d-e9ab-42f6-8f89-fa49792f1fbf', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'CRS-09', 'GOLANG', 'IN_PROGRESS', 47.00, NULL, NOW() - interval '16 days', NULL)
ON CONFLICT (user_id, lms_course_id) DO NOTHING;

-- ==============================================================================
-- DT-04 SEED DATA & INDEXES: Bảng candidate_profiles và chỉ mục truy vấn gộp
-- ==============================================================================

CREATE TABLE IF NOT EXISTS candidate_profiles (
    user_id UUID PRIMARY KEY,
    full_name VARCHAR(200) NOT NULL,
    email VARCHAR(200),
    phone VARCHAR(50),
    class_code VARCHAR(50),
    course_name VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_enrollments_status ON enrollments(status);
CREATE INDEX IF NOT EXISTS idx_candidate_profiles_class_course ON candidate_profiles(class_code, course_name);

INSERT INTO candidate_profiles (user_id, full_name, email, phone, class_code, course_name) VALUES
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'Nguyễn Văn An', 'candidate1@rikkeijobs.test', '0912345600', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java'),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'Trần Thị Bình', 'candidate2@rikkeijobs.test', '0912345737', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React'),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Lê Hoàng Cường', 'candidate3@rikkeijobs.test', '0912345874', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack'),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'Phạm Thu Dung', 'candidate4@rikkeijobs.test', '0912346011', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data'),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'Vũ Đức Giang', 'candidate5@rikkeijobs.test', '0912346148', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native'),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'Đỗ Thị Hương', 'candidate6@rikkeijobs.test', '0912346285', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động'),
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'Hoàng Văn Hải', 'candidate7@rikkeijobs.test', '0912346422', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS'),
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 'Bùi Thị Khánh', 'candidate8@rikkeijobs.test', '0912346559', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer'),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'Đặng Quốc Khánh', 'candidate9@rikkeijobs.test', '0912346696', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java'),
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 'Ngô Mai Linh', 'candidate10@rikkeijobs.test', '0912346833', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React'),
    ('84e1f7fb-48da-480c-ab2a-799f6d931982', 'Dương Văn Long', 'candidate11@rikkeijobs.test', '0912346970', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack'),
    ('47687ff7-7211-405f-a081-230fad46f127', 'Lý Thị Minh', 'candidate12@rikkeijobs.test', '0912347107', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data'),
    ('a3692669-b304-40c2-a999-50695e5fedb6', 'Trịnh Văn Nam', 'candidate13@rikkeijobs.test', '0912347244', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native'),
    ('f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'Phan Thị Nga', 'candidate14@rikkeijobs.test', '0912347381', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động'),
    ('988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'Tạ Hoàng Phúc', 'candidate15@rikkeijobs.test', '0912347518', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS'),
    ('56de20bd-ad10-4cd8-a732-7d41b40b6734', 'Cao Thị Quỳnh', 'candidate16@rikkeijobs.test', '0912347655', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer'),
    ('7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'Lương Văn Sơn', 'candidate17@rikkeijobs.test', '0912347792', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java'),
    ('984682cd-5097-4e07-aea4-7f6e423a80d5', 'Trương Mỹ Tâm', 'candidate18@rikkeijobs.test', '0912347929', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React'),
    ('0539425d-c9ea-42ad-a526-af16615ee51e', 'Đoàn Quốc Thắng', 'candidate19@rikkeijobs.test', '0912348066', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack'),
    ('4b20ea51-eba8-4087-a312-b142beefc5b7', 'Hà Thị Trang', 'candidate20@rikkeijobs.test', '0912348203', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data'),
    ('0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'Đinh Văn Tuấn', 'candidate21@rikkeijobs.test', '0912348340', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native'),
    ('550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'Mai Thị Uyên', 'candidate22@rikkeijobs.test', '0912348477', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động'),
    ('315a14b5-f83c-42bc-a038-39cf8340bf3a', 'Lưu Văn Việt', 'candidate23@rikkeijobs.test', '0912348614', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS'),
    ('be569c29-d7e0-482e-a485-654f2511098e', 'Đào Thị Xuân', 'candidate24@rikkeijobs.test', '0912348751', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer'),
    ('85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'Chu Văn Yên', 'candidate25@rikkeijobs.test', '0912348888', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java'),
    ('33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'Quách Bảo Anh', 'candidate26@rikkeijobs.test', '0912349025', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React'),
    ('03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'Thân Đức Bình', 'candidate27@rikkeijobs.test', '0912349162', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack'),
    ('e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'Diệp Thanh Châu', 'candidate28@rikkeijobs.test', '0912349299', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data'),
    ('26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'Nghiêm Văn Dũng', 'candidate29@rikkeijobs.test', '0912349436', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native'),
    ('5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'Khổng Thị Hà', 'candidate30@rikkeijobs.test', '0912349573', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động'),
    ('98da37df-6ea3-439a-a76b-356a87e3c39b', 'La Minh Khang', 'candidate31@rikkeijobs.test', '0912349710', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS'),
    ('55c98170-fe5f-49bf-af88-812dc97231fa', 'Ôn Thị Liên', 'candidate32@rikkeijobs.test', '0912349847', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer'),
    ('a68f2877-ef24-461c-abbf-090bb2a7c579', 'Phí Văn Nghĩa', 'candidate33@rikkeijobs.test', '0912349984', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java'),
    ('f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'Thiều Thị Oanh', 'candidate34@rikkeijobs.test', '0912350121', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React'),
    ('79518343-7d11-463f-a6ef-b199d83106da', 'Doãn Quốc Phong', 'candidate35@rikkeijobs.test', '0912350258', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack'),
    ('f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'Triệu Thị Quyên', 'candidate36@rikkeijobs.test', '0912350395', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data'),
    ('e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'Hứa Văn Thành', 'candidate37@rikkeijobs.test', '0912350532', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native'),
    ('754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'Uông Thị Thảo', 'candidate38@rikkeijobs.test', '0912350669', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động'),
    ('172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'Nông Văn Tiến', 'candidate39@rikkeijobs.test', '0912350806', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS'),
    ('1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'Vi Thị Yến', 'candidate40@rikkeijobs.test', '0912350943', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer')
ON CONFLICT (user_id) DO UPDATE SET
    full_name = EXCLUDED.full_name,
    email = EXCLUDED.email,
    phone = EXCLUDED.phone,
    class_code = EXCLUDED.class_code,
    course_name = EXCLUDED.course_name;
