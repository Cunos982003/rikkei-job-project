-- ============================================================================
-- DG-01: Mentor Evaluation Templates, Criteria, Evaluations & Scores
-- ============================================================================

ALTER TABLE evaluation_templates
    ADD COLUMN IF NOT EXISTS position VARCHAR(120),
    ADD COLUMN IF NOT EXISTS context VARCHAR(20) NOT NULL DEFAULT 'INTERNSHIP',
    ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_evaluation_templates_context'
    ) THEN
        ALTER TABLE evaluation_templates
            ADD CONSTRAINT chk_evaluation_templates_context CHECK (context IN ('INTERNSHIP', 'INTERVIEW'));
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_evaluation_templates_context_active
    ON evaluation_templates(context, active);

ALTER TABLE evaluation_criteria
    ADD COLUMN IF NOT EXISTS description TEXT;

ALTER TABLE evaluation_criteria
    ALTER COLUMN min_score SET DEFAULT 0;

-- ============================================================================
-- evaluations table
-- ============================================================================
CREATE TABLE IF NOT EXISTS evaluations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id UUID NOT NULL REFERENCES evaluation_templates(id),
    user_id UUID NOT NULL,
    mentor_id UUID NOT NULL,
    context VARCHAR(20) NOT NULL CHECK (context IN ('INTERNSHIP', 'INTERVIEW')),
    batch_id UUID,
    interview_round_id UUID,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SUBMITTED')),
    overall_comment TEXT,
    submitted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_evaluations_user_status ON evaluations(user_id, status);
CREATE INDEX IF NOT EXISTS idx_evaluations_mentor ON evaluations(mentor_id);
CREATE INDEX IF NOT EXISTS idx_evaluations_template ON evaluations(template_id);

-- ============================================================================
-- evaluation_scores table
-- ============================================================================
CREATE TABLE IF NOT EXISTS evaluation_scores (
    evaluation_id UUID NOT NULL REFERENCES evaluations(id) ON DELETE CASCADE,
    criterion_id UUID NOT NULL REFERENCES evaluation_criteria(id),
    score SMALLINT NOT NULL CHECK (score BETWEEN 0 AND 100),
    comment TEXT,
    PRIMARY KEY (evaluation_id, criterion_id)
);

CREATE INDEX IF NOT EXISTS idx_evaluation_scores_criterion ON evaluation_scores(criterion_id);

-- ============================================================================
-- Seed required skills & 2 standard DG-01 evaluation templates
-- ============================================================================
INSERT INTO skills (code, name, "group", active) VALUES
    ('JAVA', 'Java', 'BACKEND', TRUE),
    ('SPRING_BOOT', 'Spring Boot', 'BACKEND', TRUE),
    ('SQL', 'SQL', 'DATABASE', TRUE),
    ('GIT', 'Git', 'TOOLS', TRUE),
    ('TEAMWORK', 'Làm việc nhóm', 'SOFT_SKILL', TRUE)
ON CONFLICT (code) DO NOTHING;

DO $$
DECLARE
    v_intern_tpl_id UUID;
    v_interview_tpl_id UUID;
BEGIN
    SELECT id INTO v_intern_tpl_id
    FROM evaluation_templates
    WHERE name = 'Java Backend – Thực tập'
    LIMIT 1;

    IF v_intern_tpl_id IS NULL THEN
        INSERT INTO evaluation_templates (name, description, position, context, active)
        VALUES (
            'Java Backend – Thực tập',
            'Khung đánh giá năng lực thực tập sinh Java Backend theo 5 kỹ năng cốt lõi',
            'Java Backend',
            'INTERNSHIP',
            TRUE
        )
        RETURNING id INTO v_intern_tpl_id;
    END IF;

    INSERT INTO evaluation_criteria (template_id, skill_id, description, weight, min_score, required)
    SELECT v_intern_tpl_id, s.id,
           CASE s.code
               WHEN 'JAVA' THEN 'Nắm vững OOP, Collection, Stream API, Exception và xử lý đa luồng cơ bản'
               WHEN 'SPRING_BOOT' THEN 'Xây dựng REST API, Dependency Injection, Spring Data JPA và xử lý validation'
               WHEN 'SQL' THEN 'Thiết kế bảng chuẩn hóa, viết truy vấn JOIN, tối ưu index cơ bản'
               WHEN 'GIT' THEN 'Sử dụng thành thạo branch, pull request, resolve conflict theo quy trình nhóm'
               WHEN 'TEAMWORK' THEN 'Phối hợp giao tiếp tốt với mentor/thành viên, chủ động báo cáo tiến độ'
           END,
           20.00, 0, TRUE
    FROM skills s
    WHERE s.code IN ('JAVA', 'SPRING_BOOT', 'SQL', 'GIT', 'TEAMWORK')
    ON CONFLICT (template_id, skill_id) DO NOTHING;

    SELECT id INTO v_interview_tpl_id
    FROM evaluation_templates
    WHERE name = 'Phỏng vấn kỹ thuật chung'
    LIMIT 1;

    IF v_interview_tpl_id IS NULL THEN
        INSERT INTO evaluation_templates (name, description, position, context, active)
        VALUES (
            'Phỏng vấn kỹ thuật chung',
            'Khung đánh giá kỹ năng kỹ thuật và phối hợp trong buổi phỏng vấn',
            NULL,
            'INTERVIEW',
            TRUE
        )
        RETURNING id INTO v_interview_tpl_id;
    END IF;

    INSERT INTO evaluation_criteria (template_id, skill_id, description, weight, min_score, required)
    SELECT v_interview_tpl_id, s.id,
           CASE s.code
               WHEN 'JAVA' THEN 'Tư duy lập trình hướng đối tượng, cấu trúc dữ liệu và giải quyết bài toán'
               WHEN 'SQL' THEN 'Tư duy mô hình hóa dữ liệu và truy vấn cơ sở dữ liệu quan hệ'
               WHEN 'GIT' THEN 'Hiểu quy trình quản lý mã nguồn và kiểm soát phiên bản'
               WHEN 'TEAMWORK' THEN 'Khả năng trình bày giải pháp rõ ràng và phối hợp giải quyết vấn đề'
           END,
           25.00, 0, TRUE
    FROM skills s
    WHERE s.code IN ('JAVA', 'SQL', 'GIT', 'TEAMWORK')
    ON CONFLICT (template_id, skill_id) DO NOTHING;
END $$;
