-- ==============================================================================
-- V5__init_dt04_staff_upskilling.sql: Cán bộ theo dõi đào tạo bổ sung (DDL only)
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
