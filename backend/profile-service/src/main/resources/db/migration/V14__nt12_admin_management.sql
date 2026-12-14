-- NT-12: Admin Management - Skills, Weights, Evaluation Templates, Change Logs, Data Reports
-- Run this migration after V13

-- ============================================================================
-- 1. Add 'active' column to skills table
-- ============================================================================
ALTER TABLE skills
    ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;

CREATE INDEX IF NOT EXISTS idx_skills_active ON skills(active);

-- ============================================================================
-- 2. score_weights table (replaces/extends score_source_weights)
-- ============================================================================
CREATE TABLE score_weights (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source VARCHAR(20) NOT NULL UNIQUE CHECK (source IN ('LMS', 'EXAM', 'INTERNSHIP', 'MENTOR')),
    weight NUMERIC(5,2) NOT NULL CHECK (weight >= 0 AND weight <= 100),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_by UUID
);

-- Migrate existing data from score_source_weights (normalize to 100 scale)
-- Only migrate valid sources (PM is deprecated and not in new valid sources list)
INSERT INTO score_weights (source, weight, updated_at, updated_by)
SELECT source,
       CASE
           WHEN weight <= 1 THEN weight * 100  -- Convert from 0-1 scale to 0-100
           ELSE weight
       END,
       transaction_timestamp(),
       NULL
FROM score_source_weights
WHERE source IN ('LMS', 'EXAM', 'INTERNSHIP', 'MENTOR')
ON CONFLICT (source) DO UPDATE SET
    weight = EXCLUDED.weight,
    updated_at = EXCLUDED.updated_at;

-- Constraint: sum of weights must equal 100 (enforced at application level + trigger)
CREATE OR REPLACE FUNCTION check_score_weights_sum()
RETURNS TRIGGER AS $$
BEGIN
    IF (SELECT COALESCE(SUM(weight), 0) FROM score_weights) != 100 THEN
        RAISE EXCEPTION 'Total score weights must equal 100, current sum: %', (SELECT COALESCE(SUM(weight), 0) FROM score_weights);
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_score_weights_sum ON score_weights;
CREATE TRIGGER trg_score_weights_sum
    AFTER INSERT OR UPDATE OR DELETE ON score_weights
    FOR EACH STATEMENT EXECUTE FUNCTION check_score_weights_sum();

-- ============================================================================
-- 3. evaluation_templates table
-- ============================================================================
CREATE TABLE evaluation_templates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(200) NOT NULL,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    created_by UUID
);

CREATE INDEX IF NOT EXISTS idx_evaluation_templates_name ON evaluation_templates(name);

-- ============================================================================
-- 4. evaluation_criteria table
-- ============================================================================
CREATE TABLE evaluation_criteria (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id UUID NOT NULL REFERENCES evaluation_templates(id) ON DELETE CASCADE,
    skill_id UUID NOT NULL REFERENCES skills(id),
    weight NUMERIC(5,2) NOT NULL CHECK (weight > 0 AND weight <= 100),
    min_score SMALLINT NOT NULL CHECK (min_score >= 0 AND min_score <= 100),
    required BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    UNIQUE (template_id, skill_id)
);

CREATE INDEX IF NOT EXISTS idx_evaluation_criteria_template ON evaluation_criteria(template_id);
CREATE INDEX IF NOT EXISTS idx_evaluation_criteria_skill ON evaluation_criteria(skill_id);

-- ============================================================================
-- 5. change_logs table (immutable audit trail for admin edits)
-- ============================================================================
CREATE TABLE change_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    entity VARCHAR(50) NOT NULL CHECK (entity IN ('PROFILE', 'EVIDENCE', 'SKILL', 'TEMPLATE', 'WEIGHT')),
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

-- Trigger to prevent UPDATE/DELETE on change_logs (immutable)
CREATE OR REPLACE FUNCTION prevent_change_logs_modification()
RETURNS TRIGGER AS $$
BEGIN
    RAISE EXCEPTION 'change_logs is append-only: UPDATE and DELETE are not allowed';
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_prevent_change_logs_update ON change_logs;
CREATE TRIGGER trg_prevent_change_logs_update
    BEFORE UPDATE OR DELETE ON change_logs
    FOR EACH ROW EXECUTE FUNCTION prevent_change_logs_modification();

-- ============================================================================
-- 6. data_reports table (candidate reports on evidence issues)
-- ============================================================================
CREATE TABLE data_reports (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    evidence_id UUID NOT NULL REFERENCES skill_evidences(id) ON DELETE CASCADE,
    content TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'RESOLVED', 'REJECTED')),
    resolution TEXT,
    resolved_by UUID,
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_data_reports_user ON data_reports(user_id);
CREATE INDEX IF NOT EXISTS idx_data_reports_evidence ON data_reports(evidence_id);
CREATE INDEX IF NOT EXISTS idx_data_reports_status ON data_reports(status);
CREATE INDEX IF NOT EXISTS idx_data_reports_created ON data_reports(created_at DESC);

-- ============================================================================
-- 7. Initial data for evaluation_templates (sample)
-- ============================================================================
INSERT INTO evaluation_templates (name, description, created_by) VALUES
    ('Mẫu phiếu đánh giá kỹ năng kỹ thuật', 'Phiếu đánh giá chuẩn cho các kỹ năng lập trình, framework, database', NULL),
    ('Mẫu phiếu đánh giá Soft Skill', 'Phiếu đánh giá kỹ năng mềm: giao tiếp, làm việc nhóm, tư duy phản biện', NULL)
ON CONFLICT DO NOTHING;

-- ============================================================================
-- 8. Comment on tables
-- ============================================================================
COMMENT ON TABLE score_weights IS 'Trọng số tính điểm theo nguồn bằng chứng (tổng = 100)';
COMMENT ON TABLE evaluation_templates IS 'Mẫu phiếu đánh giá kỹ năng do ADMIN cấu hình';
COMMENT ON TABLE evaluation_criteria IS 'Tiêu chí chi tiết trong mẫu phiếu: kỹ năng, trọng số, điểm tối thiểu, bắt buộc';
COMMENT ON TABLE change_logs IS 'Nhật ký thay đổi bất biến do ADMIN thực hiện (không cho UPDATE/DELETE)';
COMMENT ON TABLE data_reports IS 'Báo cáo dữ liệu sai của ứng viên đối với bằng chứng';