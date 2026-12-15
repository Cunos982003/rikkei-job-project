-- ============================================================================
-- V20: Mentor Intern Management Spec Templates, Criteria Groups & Period Label
-- ============================================================================

ALTER TABLE evaluations
    ADD COLUMN IF NOT EXISTS period_label VARCHAR(120);

ALTER TABLE evaluation_criteria
    ADD COLUMN IF NOT EXISTS category VARCHAR(80);

-- Backfill standard 4-group categories for existing V15 criteria
UPDATE evaluation_criteria ec
SET category = CASE s.code
    WHEN 'JAVA' THEN 'Kiến thức chuyên môn'
    WHEN 'SPRING_BOOT' THEN 'Kiến thức chuyên môn'
    WHEN 'SQL' THEN 'Kiến thức chuyên môn'
    WHEN 'GIT' THEN 'Kỹ năng thực hành'
    WHEN 'TEAMWORK' THEN 'Kỹ năng mềm'
    ELSE COALESCE(ec.category, 'Kiến thức chuyên môn')
END
FROM skills s
WHERE ec.skill_id = s.id
  AND ec.category IS NULL;

-- Ensure required skills exist cleanly on both fresh and seeded databases
INSERT INTO skills (code, name, "group", active) VALUES
    ('JAVA', 'Java', 'BACKEND', TRUE),
    ('SPRING_BOOT', 'Spring Boot', 'BACKEND', TRUE),
    ('SQL', 'SQL', 'DATABASE', TRUE),
    ('GIT', 'Git', 'TOOLS', TRUE),
    ('TEAMWORK', 'Làm việc nhóm', 'SOFT_SKILL', TRUE),
    ('COMMUNICATION', 'Giao tiếp', 'SOFT_SKILL', TRUE),
    ('PROBLEM_SOLVING', 'Giải quyết vấn đề', 'SOFT_SKILL', TRUE),
    ('TESTING', 'Kiểm thử & Chất lượng', 'QUALITY', TRUE),
    ('DESIGN_PATTERNS', 'Kiến thức nền tảng & Thiết kế', 'BACKEND', TRUE),
    ('PROACTIVITY', 'Tính chủ động', 'SOFT_SKILL', TRUE),
    ('RESPONSIBILITY', 'Tinh thần trách nhiệm & Kỷ luật', 'SOFT_SKILL', TRUE),
    ('REACT', 'React', 'FRONTEND', TRUE),
    ('TYPESCRIPT', 'TypeScript', 'FRONTEND', TRUE),
    ('REST_API', 'REST API', 'BACKEND', TRUE)
ON CONFLICT (code) DO NOTHING;

DO $$
DECLARE
    v_general_tpl_id UUID;
    v_fe_tpl_id UUID;
BEGIN
    -- 1. General 4-group IOC Internship Evaluation Template (Spec Section 7.1)
    SELECT id INTO v_general_tpl_id
    FROM evaluation_templates
    WHERE name = 'Đánh giá Thực tập sinh IOC – 4 nhóm năng lực'
    LIMIT 1;

    IF v_general_tpl_id IS NULL THEN
        INSERT INTO evaluation_templates (name, description, position, context, active)
        VALUES (
            'Đánh giá Thực tập sinh IOC – 4 nhóm năng lực',
            'Mẫu chuẩn 4 nhóm tiêu chí (Kiến thức chuyên môn, Kỹ năng thực hành, Kỹ năng mềm, Thái độ làm việc) áp dụng chung cho mọi vị trí thực tập',
            NULL,
            'INTERNSHIP',
            TRUE
        )
        RETURNING id INTO v_general_tpl_id;
    END IF;

    INSERT INTO evaluation_criteria (template_id, skill_id, category, description, weight, min_score, required)
    SELECT v_general_tpl_id, s.id, v.category, v.description, v.weight, 0, TRUE
    FROM (
        VALUES
            ('DESIGN_PATTERNS', 'Kiến thức chuyên môn', 'Mức độ hiểu biết kiến thức chuyên môn và thiết kế giải pháp', 10.00::numeric(5,2)),
            ('PROBLEM_SOLVING', 'Kiến thức chuyên môn', 'Khả năng nắm bắt yêu cầu công việc và phân tích giải quyết vấn đề', 15.00::numeric(5,2)),
            ('TESTING',         'Kỹ năng thực hành',   'Khả năng hoàn thành nhiệm vụ được giao, chất lượng và độ chính xác kết quả', 15.00::numeric(5,2)),
            ('GIT',             'Kỹ năng thực hành',   'Áp dụng kiến thức, công cụ quản lý mã nguồn và quy chuẩn kỹ thuật vào thực tế', 15.00::numeric(5,2)),
            ('COMMUNICATION',   'Kỹ năng mềm',         'Giao tiếp, trao đổi và báo cáo tiến độ rõ ràng với mentor và đồng đội', 12.50::numeric(5,2)),
            ('TEAMWORK',        'Kỹ năng mềm',         'Phối hợp làm việc nhóm, tiếp thu phản hồi và hỗ trợ thành viên', 12.50::numeric(5,2)),
            ('PROACTIVITY',     'Thái độ làm việc',    'Tính chủ động tìm hiểu, đề xuất giải pháp và học hỏi công nghệ mới', 10.00::numeric(5,2)),
            ('RESPONSIBILITY',  'Thái độ làm việc',    'Tinh thần trách nhiệm, tuân thủ quy định và đảm bảo deadline được giao', 10.00::numeric(5,2))
    ) AS v(skill_code, category, description, weight)
    JOIN skills s ON s.code = v.skill_code
    ON CONFLICT (template_id, skill_id) DO UPDATE SET
        category = COALESCE(evaluation_criteria.category, EXCLUDED.category);

    -- 2. Frontend / Mobile Internship Template
    SELECT id INTO v_fe_tpl_id
    FROM evaluation_templates
    WHERE name = 'Frontend / Mobile – Thực tập'
    LIMIT 1;

    IF v_fe_tpl_id IS NULL THEN
        INSERT INTO evaluation_templates (name, description, position, context, active)
        VALUES (
            'Frontend / Mobile – Thực tập',
            'Khung đánh giá năng lực thực tập sinh Frontend React / Mobile App theo kỹ năng thực chiến',
            'Frontend / Mobile',
            'INTERNSHIP',
            TRUE
        )
        RETURNING id INTO v_fe_tpl_id;
    END IF;

    INSERT INTO evaluation_criteria (template_id, skill_id, category, description, weight, min_score, required)
    SELECT v_fe_tpl_id, s.id, v.category, v.description, v.weight, 0, TRUE
    FROM (
        VALUES
            ('REACT',      'Kiến thức chuyên môn', 'Xây dựng UI component, quản lý state và vòng đời ứng dụng Frontend/Mobile', 20.00::numeric(5,2)),
            ('TYPESCRIPT', 'Kiến thức chuyên môn', 'Sử dụng TypeScript chặt chẽ, tối ưu kiểu dữ liệu và xử lý bất đồng bộ', 20.00::numeric(5,2)),
            ('REST_API',   'Kỹ năng thực hành',   'Tích hợp API, xử lý loading/error state và đồng bộ dữ liệu thực tế', 20.00::numeric(5,2)),
            ('GIT',        'Kỹ năng thực hành',   'Quản lý branch, pull request, review code và giải quyết conflict hiệu quả', 20.00::numeric(5,2)),
            ('TEAMWORK',   'Kỹ năng mềm',         'Phối hợp với Backend/QA/Mentor, chủ động báo cáo tiến độ đúng hạn', 20.00::numeric(5,2))
    ) AS v(skill_code, category, description, weight)
    JOIN skills s ON s.code = v.skill_code
    ON CONFLICT (template_id, skill_id) DO UPDATE SET
        category = COALESCE(evaluation_criteria.category, EXCLUDED.category);
END $$;
