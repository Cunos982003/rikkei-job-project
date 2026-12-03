-- ==============================================================================
-- V3__init_dt02_enrollments_and_mappings.sql: Gợi ý khóa học LMS & Ghi danh (DDL only)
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
