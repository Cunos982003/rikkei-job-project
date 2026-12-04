-- ==============================================================================
-- V2__init_courses_and_skill_map.sql: Khóa học bổ sung & ánh xạ kỹ năng (DDL only)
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
