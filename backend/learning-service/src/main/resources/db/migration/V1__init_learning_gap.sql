-- ==============================================================================
-- V1__init_learning_gap.sql: Khởi tạo bảng cho module Đào tạo bổ sung (DT-01)
-- (Schema DDL only; sample seed data is in infra/seed/05_seed_learning_db.sql)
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
