CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS skills (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    "group" VARCHAR(50) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

ALTER TABLE skills ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;
CREATE INDEX IF NOT EXISTS idx_skills_active ON skills(active);

CREATE TABLE IF NOT EXISTS skill_mappings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source VARCHAR(20) NOT NULL CHECK (source IN ('LMS','EXAM','PM')),
    source_code VARCHAR(50) NOT NULL,
    skill_id UUID NOT NULL REFERENCES skills(id),
    weight NUMERIC(3,2) NOT NULL CHECK (weight > 0 AND weight <= 1),
    UNIQUE (source, source_code, skill_id)
);

CREATE TABLE IF NOT EXISTS skill_evidences (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    skill_id UUID NOT NULL REFERENCES skills(id),
    source VARCHAR(20) NOT NULL CHECK (source IN ('LMS','EXAM','PM','INTERNSHIP','MENTOR','SELF')),
    source_ref VARCHAR(100) NOT NULL,
    title VARCHAR(200) NOT NULL,
    score SMALLINT NOT NULL CHECK (score BETWEEN 0 AND 100),
    recorded_at TIMESTAMPTZ NOT NULL,
    verified BOOLEAN NOT NULL,
    UNIQUE (user_id, skill_id, source, source_ref)
);

CREATE TABLE IF NOT EXISTS skill_scores (
    user_id UUID NOT NULL,
    skill_id UUID NOT NULL REFERENCES skills(id),
    verified_score SMALLINT,
    self_score SMALLINT,
    level VARCHAR(20) NOT NULL CHECK (level IN ('Cơ bản','Khá','Vững','Nâng cao')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    PRIMARY KEY (user_id, skill_id)
);

CREATE INDEX IF NOT EXISTS idx_skill_evidences_user_skill ON skill_evidences(user_id, skill_id);
CREATE INDEX IF NOT EXISTS idx_skill_mappings_source_code ON skill_mappings(source, source_code);

CREATE TABLE IF NOT EXISTS internships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), user_id UUID NOT NULL, batch_id VARCHAR(100) NOT NULL,
    batch_name VARCHAR(200), group_name VARCHAR(200), topic_name VARCHAR(300), mentor_email VARCHAR(200),
    start_date DATE, end_date DATE, final_score NUMERIC(5,2), synced_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    UNIQUE(user_id, batch_id)
);
ALTER TABLE internships ADD COLUMN IF NOT EXISTS job_id UUID;
ALTER TABLE internships ADD COLUMN IF NOT EXISTS job_title VARCHAR(255);
ALTER TABLE internships ADD COLUMN IF NOT EXISTS company_name VARCHAR(255);
ALTER TABLE internships ADD COLUMN IF NOT EXISTS mentor_id UUID;
ALTER TABLE internships ADD COLUMN IF NOT EXISTS source VARCHAR(30) NOT NULL DEFAULT 'PM';
ALTER TABLE internships ADD COLUMN IF NOT EXISTS status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE internships ADD COLUMN IF NOT EXISTS removed_at TIMESTAMPTZ;
ALTER TABLE internships ADD COLUMN IF NOT EXISTS removal_reason TEXT;

CREATE TABLE IF NOT EXISTS mentor_candidate_assignments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    mentor_id UUID NOT NULL,
    mentor_email VARCHAR(200) NOT NULL,
    candidate_user_id UUID NOT NULL,
    batch_id VARCHAR(100) NOT NULL DEFAULT '',
    job_id UUID,
    source VARCHAR(30) NOT NULL DEFAULT 'IOC_PM',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    assigned_by UUID,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);
CREATE TABLE IF NOT EXISTS internship_tasks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), internship_id UUID NOT NULL REFERENCES internships(id) ON DELETE CASCADE,
    title VARCHAR(300) NOT NULL, accepted_score NUMERIC(5,2), accepted_at TIMESTAMPTZ,
    UNIQUE(internship_id, title)
);
CREATE TABLE IF NOT EXISTS portfolio_projects (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), user_id UUID NOT NULL, source VARCHAR(20) NOT NULL,
    source_ref VARCHAR(100) NOT NULL, name VARCHAR(300) NOT NULL, role VARCHAR(300), created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    UNIQUE(user_id, source, source_ref)
);

-- HS-03 Portfolio extensions
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS internship_id UUID REFERENCES internships(id);
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS description TEXT;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS tech_stack TEXT;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS repo_url VARCHAR(500);
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS demo_url VARCHAR(500);
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS start_date DATE;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS end_date DATE;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS visible BOOLEAN NOT NULL DEFAULT true;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS sort_order INT NOT NULL DEFAULT 0;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp();

CREATE INDEX IF NOT EXISTS idx_portfolio_projects_user_id ON portfolio_projects(user_id);
CREATE INDEX IF NOT EXISTS idx_portfolio_projects_internship_id ON portfolio_projects(internship_id);
CREATE INDEX IF NOT EXISTS idx_portfolio_projects_visible_sort ON portfolio_projects(user_id, visible, sort_order);

CREATE TABLE IF NOT EXISTS portfolio_media (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES portfolio_projects(id) ON DELETE CASCADE,
    url VARCHAR(500) NOT NULL,
    media_type VARCHAR(20) NOT NULL CHECK (media_type IN ('IMAGE')),
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_portfolio_media_project_id ON portfolio_media(project_id);

-- Candidate Profile Tables
CREATE TABLE IF NOT EXISTS candidate_profiles (
    user_id UUID PRIMARY KEY,
    full_name VARCHAR(200),
    dob DATE,
    gender VARCHAR(20),
    phone VARCHAR(50),
    email VARCHAR(200),
    address VARCHAR(500),
    avatar_url VARCHAR(500),
    headline VARCHAR(500),
    summary TEXT,
    program VARCHAR(100),
    class_code VARCHAR(50),
    course_name VARCHAR(200),
    visibility VARCHAR(20) NOT NULL DEFAULT 'PRIVATE' CHECK (visibility IN ('PRIVATE', 'PENDING', 'PUBLIC', 'REJECTED', 'RECRUITER')),
    consent_at TIMESTAMPTZ,
    consent_withdrawn_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    version BIGINT NOT NULL DEFAULT 0
);

-- Nâng cấp database đã tồn tại từ HS-02: CREATE TABLE IF NOT EXISTS ở trên là no-op
-- với bảng đã có, nên cột và ràng buộc mới phải thêm bằng ALTER TABLE.
ALTER TABLE candidate_profiles ADD COLUMN IF NOT EXISTS consent_at TIMESTAMPTZ;
ALTER TABLE candidate_profiles ADD COLUMN IF NOT EXISTS consent_withdrawn_at TIMESTAMPTZ;
ALTER TABLE candidate_profiles ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp();
ALTER TABLE candidate_profiles ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE candidate_profiles DROP CONSTRAINT IF EXISTS candidate_profiles_visibility_check;
ALTER TABLE candidate_profiles ADD CONSTRAINT candidate_profiles_visibility_check
    CHECK (visibility IN ('PRIVATE', 'PENDING', 'PUBLIC', 'REJECTED', 'RECRUITER'));

CREATE TABLE IF NOT EXISTS educations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    school VARCHAR(200) NOT NULL,
    major VARCHAR(200),
    from_date DATE,
    to_date DATE,
    gpa NUMERIC(3,2),
    note TEXT
);

CREATE TABLE IF NOT EXISTS certificates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    name VARCHAR(200) NOT NULL,
    issuer VARCHAR(200),
    issued_at DATE,
    expires_at DATE,
    file_url VARCHAR(500),
    file_type VARCHAR(50)
);

CREATE INDEX IF NOT EXISTS idx_educations_user_id ON educations(user_id);
CREATE INDEX IF NOT EXISTS idx_certificates_user_id ON certificates(user_id);

-- Profile Visibility Workflow Tables
CREATE TABLE IF NOT EXISTS profile_reviews (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    action VARCHAR(20) NOT NULL CHECK (action IN ('SUBMIT','APPROVE','REJECT','WITHDRAW')),
    reason TEXT,
    actor_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_profile_reviews_user_id ON profile_reviews(user_id);

-- Composite index for efficient review history queries (user_id + action + created_at DESC)
CREATE INDEX IF NOT EXISTS idx_profile_reviews_user_action_created
    ON profile_reviews(user_id, action, created_at DESC);

-- Partial unique index: prevent duplicate APPROVE/REJECT per user
-- Only one APPROVE and one REJECT allowed per profile (prevents race condition)
CREATE UNIQUE INDEX IF NOT EXISTS uq_profile_reviews_user_approve
    ON profile_reviews(user_id) WHERE action = 'APPROVE';
CREATE UNIQUE INDEX IF NOT EXISTS uq_profile_reviews_user_reject
    ON profile_reviews(user_id) WHERE action = 'REJECT';

-- Profile edit audit trail (HS-06)
CREATE TABLE IF NOT EXISTS profile_edits (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    field VARCHAR(100) NOT NULL,
    old_value TEXT,
    new_value TEXT,
    reason TEXT NOT NULL,
    staff_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_profile_edits_user_id ON profile_edits(user_id);
CREATE INDEX IF NOT EXISTS idx_profile_edits_staff_id ON profile_edits(staff_id);

-- Composite index for queue: filter by visibility + sort by updated_at (oldest first)
CREATE INDEX IF NOT EXISTS idx_candidate_profiles_visibility_updated
    ON candidate_profiles(visibility, updated_at);

-- File metadata (chứng chỉ, ảnh minh chứng, ảnh đại diện)
CREATE TABLE IF NOT EXISTS files (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    storage_path VARCHAR(500) NOT NULL,
    purpose VARCHAR(30) NOT NULL CHECK (purpose IN ('CERTIFICATE', 'EVIDENCE', 'AVATAR')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_files_user_id ON files(user_id);

-- Trọng số giữa các nguồn bằng chứng khi tính chỉ số tổng hợp
CREATE TABLE IF NOT EXISTS score_source_weights (
    source VARCHAR(20) PRIMARY KEY CHECK (source IN ('LMS', 'EXAM', 'PM', 'INTERNSHIP', 'MENTOR', 'SELF')),
    weight NUMERIC(3,2) NOT NULL CHECK (weight > 0 AND weight <= 1)
);

-- Quy tắc cấp huy hiệu theo kỹ năng
CREATE TABLE IF NOT EXISTS badge_rules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(150),
    icon VARCHAR(50),
    description TEXT,
    skill_id UUID REFERENCES skills(id),
    min_score NUMERIC(5,2) CHECK (min_score >= 0 AND min_score <= 100),
    need_internship_task BOOLEAN NOT NULL DEFAULT FALSE,
    rule_json TEXT
);

-- Huy hiệu đã cấp cho hồ sơ ứng viên
CREATE TABLE IF NOT EXISTS profile_badges (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    badge_rule_id UUID NOT NULL REFERENCES badge_rules(id),
    granted_type VARCHAR(10) NOT NULL CHECK (granted_type IN ('AUTO', 'MANUAL')),
    granted_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    revoked_at TIMESTAMPTZ,
    UNIQUE (user_id, badge_rule_id)
);

CREATE INDEX IF NOT EXISTS idx_profile_badges_user_id ON profile_badges(user_id);

-- Nhật ký đồng bộ định kỳ từ các hệ thống nguồn
CREATE TABLE IF NOT EXISTS sync_runs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    started_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    completed_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL CHECK (status IN ('RUNNING', 'SUCCESS', 'PARTIAL', 'FAILED')),
    error TEXT
);

-- Chi tiết từng nguồn trong một lượt đồng bộ (một nguồn lỗi không dừng cả lượt)
CREATE TABLE IF NOT EXISTS sync_run_sources (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id UUID NOT NULL REFERENCES sync_runs(id) ON DELETE CASCADE,
    source VARCHAR(20) NOT NULL CHECK (source IN ('LMS', 'EXAM', 'PM')),
    status VARCHAR(20) NOT NULL CHECK (status IN ('RUNNING', 'SUCCESS', 'FAILED')),
    started_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    completed_at TIMESTAMPTZ,
    records_processed INT NOT NULL DEFAULT 0,
    error TEXT,
    UNIQUE (run_id, source)
);

CREATE INDEX IF NOT EXISTS idx_sync_run_sources_run_id ON sync_run_sources(run_id);

-- V2: Admin badge management extensions
ALTER TABLE profile_badges DROP CONSTRAINT IF EXISTS profile_badges_user_id_badge_rule_id_key;
ALTER TABLE profile_badges ADD COLUMN IF NOT EXISTS grant_reason TEXT;
ALTER TABLE profile_badges ADD COLUMN IF NOT EXISTS grant_admin_id UUID;
ALTER TABLE profile_badges ADD COLUMN IF NOT EXISTS revoke_reason TEXT;
ALTER TABLE profile_badges ADD COLUMN IF NOT EXISTS revoke_admin_id UUID;
CREATE UNIQUE INDEX IF NOT EXISTS uq_profile_badges_active ON profile_badges(user_id, badge_rule_id) WHERE revoked_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_profile_badges_history ON profile_badges(user_id, granted_at DESC);
CREATE INDEX IF NOT EXISTS idx_profile_badges_admin ON profile_badges(grant_admin_id, revoke_admin_id);

-- V14: NT-12 Admin Management tables
CREATE TABLE IF NOT EXISTS score_weights (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source VARCHAR(20) NOT NULL UNIQUE CHECK (source IN ('LMS', 'EXAM', 'INTERNSHIP', 'MENTOR')),
    weight NUMERIC(5,2) NOT NULL CHECK (weight >= 0 AND weight <= 100),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_by UUID
);

INSERT INTO score_weights (source, weight) VALUES
    ('LMS', 25.00),
    ('EXAM', 25.00),
    ('INTERNSHIP', 25.00),
    ('MENTOR', 25.00)
ON CONFLICT (source) DO NOTHING;

CREATE TABLE IF NOT EXISTS evaluation_templates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(200) NOT NULL,
    description TEXT,
    position VARCHAR(120),
    context VARCHAR(20) NOT NULL DEFAULT 'INTERNSHIP' CHECK (context IN ('INTERNSHIP', 'INTERVIEW')),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    created_by UUID
);

ALTER TABLE evaluation_templates ADD COLUMN IF NOT EXISTS position VARCHAR(120);
ALTER TABLE evaluation_templates ADD COLUMN IF NOT EXISTS context VARCHAR(20) NOT NULL DEFAULT 'INTERNSHIP';
ALTER TABLE evaluation_templates ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;
CREATE INDEX IF NOT EXISTS idx_evaluation_templates_name ON evaluation_templates(name);
CREATE INDEX IF NOT EXISTS idx_evaluation_templates_context_active ON evaluation_templates(context, active);

CREATE TABLE IF NOT EXISTS evaluation_criteria (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id UUID NOT NULL REFERENCES evaluation_templates(id) ON DELETE CASCADE,
    skill_id UUID NOT NULL REFERENCES skills(id),
    description TEXT,
    weight NUMERIC(5,2) NOT NULL CHECK (weight > 0 AND weight <= 100),
    min_score SMALLINT NOT NULL DEFAULT 0 CHECK (min_score >= 0 AND min_score <= 100),
    required BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    UNIQUE (template_id, skill_id)
);

ALTER TABLE evaluation_criteria ADD COLUMN IF NOT EXISTS description TEXT;
CREATE INDEX IF NOT EXISTS idx_evaluation_criteria_template ON evaluation_criteria(template_id);
CREATE INDEX IF NOT EXISTS idx_evaluation_criteria_skill ON evaluation_criteria(skill_id);

CREATE TABLE IF NOT EXISTS change_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    entity VARCHAR(50) NOT NULL CHECK (entity IN ('PROFILE', 'EVIDENCE', 'SKILL', 'TEMPLATE', 'WEIGHT', 'SCORE_ADJUSTMENT')),
    entity_id UUID NOT NULL,
    field VARCHAR(100) NOT NULL,
    old_value TEXT,
    new_value TEXT,
    reason TEXT NOT NULL,
    admin_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_change_logs_entity ON change_logs(entity, entity_id);
CREATE INDEX IF NOT EXISTS idx_change_logs_admin ON change_logs(admin_id);
CREATE INDEX IF NOT EXISTS idx_change_logs_created ON change_logs(created_at DESC);

-- V15: DG-01 Mentor evaluations tables
CREATE TABLE IF NOT EXISTS evaluations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id UUID NOT NULL REFERENCES evaluation_templates(id),
    user_id UUID NOT NULL,
    mentor_id UUID NOT NULL,
    context VARCHAR(20) NOT NULL CHECK (context IN ('INTERNSHIP', 'INTERVIEW')),
    batch_id VARCHAR(100),
    interview_round_id UUID,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SUBMITTED')),
    overall_comment TEXT,
    submitted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_evaluations_user_status ON evaluations(user_id, status);
CREATE INDEX IF NOT EXISTS idx_evaluations_mentor ON evaluations(mentor_id);
CREATE INDEX IF NOT EXISTS idx_evaluations_mentor_status ON evaluations(mentor_id, status);
CREATE INDEX IF NOT EXISTS idx_evaluations_template ON evaluations(template_id);
CREATE INDEX IF NOT EXISTS idx_internships_mentor_email_lower ON internships(LOWER(mentor_email));

CREATE TABLE IF NOT EXISTS evaluation_scores (
    evaluation_id UUID NOT NULL REFERENCES evaluations(id) ON DELETE CASCADE,
    criterion_id UUID NOT NULL REFERENCES evaluation_criteria(id),
    score SMALLINT NOT NULL CHECK (score BETWEEN 0 AND 100),
    comment TEXT,
    PRIMARY KEY (evaluation_id, criterion_id)
);

CREATE INDEX IF NOT EXISTS idx_evaluation_scores_criterion ON evaluation_scores(criterion_id);

-- V16: DG-03 Composite Competency Scores, Score Adjustments & Badge Rules
CREATE TABLE IF NOT EXISTS score_adjustments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    skill_id UUID NOT NULL REFERENCES skills(id),
    old_score SMALLINT,
    new_score SMALLINT NOT NULL CHECK (new_score BETWEEN 0 AND 100),
    reason TEXT NOT NULL,
    admin_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    removed_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_score_adjustments_active
    ON score_adjustments(user_id, skill_id)
    WHERE removed_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_score_adjustments_user
    ON score_adjustments(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS candidate_composite_scores (
    user_id UUID PRIMARY KEY,
    overall_score SMALLINT NOT NULL DEFAULT 0 CHECK (overall_score BETWEEN 0 AND 100),
    level VARCHAR(20) NOT NULL CHECK (level IN ('Cơ bản', 'Khá', 'Vững', 'Nâng cao')),
    verified_skill_count INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

ALTER TABLE badge_rules ADD COLUMN IF NOT EXISTS name VARCHAR(150);
ALTER TABLE badge_rules ADD COLUMN IF NOT EXISTS icon VARCHAR(50);
ALTER TABLE badge_rules ADD COLUMN IF NOT EXISTS description TEXT;
ALTER TABLE badge_rules ADD COLUMN IF NOT EXISTS rule_json TEXT;
ALTER TABLE badge_rules ALTER COLUMN min_score DROP NOT NULL;

ALTER TABLE change_logs DROP CONSTRAINT IF EXISTS change_logs_entity_check;
ALTER TABLE change_logs ADD CONSTRAINT change_logs_entity_check
    CHECK (entity IN ('PROFILE', 'EVIDENCE', 'SKILL', 'TEMPLATE', 'WEIGHT', 'SCORE_ADJUSTMENT'));