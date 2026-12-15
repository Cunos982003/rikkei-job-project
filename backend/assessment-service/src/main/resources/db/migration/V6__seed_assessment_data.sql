-- =============================================================================
-- Assessment DB V6: Seed Skills, PM Mappings, Badge Rules & Evaluation Templates
-- =============================================================================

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

INSERT INTO skill_mappings (source, source_code, skill_id, weight)
SELECT 'PM', v.source_code, s.id, v.weight
FROM (
    VALUES
        ('JAVA_BACKEND', 'JAVA', 0.40::numeric(3,2)),
        ('JAVA_BACKEND', 'SPRING_BOOT', 0.35::numeric(3,2)),
        ('JAVA_BACKEND', 'SQL', 0.25::numeric(3,2)),
        ('IOC_JAVA', 'JAVA', 0.60::numeric(3,2)),
        ('IOC_JAVA', 'TEAMWORK', 0.40::numeric(3,2)),
        ('JAVA', 'JAVA', 0.50::numeric(3,2)),
        ('JAVA', 'SPRING_BOOT', 0.25::numeric(3,2)),
        ('JAVA', 'SQL', 0.25::numeric(3,2)),
        ('IOC-2026-B1', 'SPRING_BOOT', 0.60::numeric(3,2)),
        ('IOC-2026-B1', 'TEAMWORK', 0.40::numeric(3,2))
) AS v(source_code, skill_code, weight)
JOIN skills s ON s.code = v.skill_code
ON CONFLICT (source, source_code, skill_id) DO NOTHING;

INSERT INTO badge_rules (code, name, icon, description, skill_id, min_score, need_internship_task, rule_json)
SELECT
    'BR-JAVA-EXPERT',
    'Java Thành thạo',
    '☕',
    'Điểm kỹ năng Java đạt từ 85 trở lên và có bằng chứng xác thực từ ít nhất 2 nguồn',
    (SELECT id FROM skills WHERE code IN ('JAVA_CORE', 'JAVA') ORDER BY CASE code WHEN 'JAVA_CORE' THEN 0 ELSE 1 END LIMIT 1),
    85.00,
    FALSE,
    '{"type":"SKILL_THRESHOLD","skillCodes":["JAVA","JAVA_CORE"],"minScore":85,"minSources":2,"needInternshipTask":false}'
ON CONFLICT (code) DO UPDATE SET
    name = COALESCE(badge_rules.name, EXCLUDED.name),
    icon = COALESCE(badge_rules.icon, EXCLUDED.icon),
    description = COALESCE(badge_rules.description, EXCLUDED.description),
    rule_json = COALESCE(badge_rules.rule_json, EXCLUDED.rule_json);

INSERT INTO badge_rules (code, name, icon, description, skill_id, min_score, need_internship_task, rule_json)
VALUES (
    'BR-IOC-COMPLETE',
    'Hoàn thành IOC',
    '🎓',
    'Có ít nhất một đợt thực tập IOC với điểm tổng kết từ 7.0 trở lên',
    NULL,
    NULL,
    FALSE,
    '{"type":"IOC_COMPLETION","minFinalScore":7.0}'
)
ON CONFLICT (code) DO UPDATE SET
    name = COALESCE(badge_rules.name, EXCLUDED.name),
    icon = COALESCE(badge_rules.icon, EXCLUDED.icon),
    description = COALESCE(badge_rules.description, EXCLUDED.description),
    rule_json = COALESCE(badge_rules.rule_json, EXCLUDED.rule_json);

DO $$
DECLARE
    v_intern_tpl_id UUID;
    v_interview_tpl_id UUID;
    v_general_tpl_id UUID;
    v_fe_tpl_id UUID;
BEGIN
    SELECT id INTO v_intern_tpl_id FROM evaluation_templates WHERE name = 'Java Backend – Thực tập' LIMIT 1;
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

    INSERT INTO evaluation_criteria (template_id, skill_id, category, description, weight, min_score, required)
    SELECT v_intern_tpl_id, s.id,
           CASE s.code
               WHEN 'JAVA' THEN 'Kiến thức chuyên môn'
               WHEN 'SPRING_BOOT' THEN 'Kiến thức chuyên môn'
               WHEN 'SQL' THEN 'Kiến thức chuyên môn'
               WHEN 'GIT' THEN 'Kỹ năng thực hành'
               WHEN 'TEAMWORK' THEN 'Kỹ năng mềm'
           END,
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

    SELECT id INTO v_interview_tpl_id FROM evaluation_templates WHERE name = 'Phỏng vấn kỹ thuật chung' LIMIT 1;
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

    INSERT INTO evaluation_criteria (template_id, skill_id, category, description, weight, min_score, required)
    SELECT v_interview_tpl_id, s.id,
           CASE s.code
               WHEN 'JAVA' THEN 'Kiến thức chuyên môn'
               WHEN 'SQL' THEN 'Kiến thức chuyên môn'
               WHEN 'GIT' THEN 'Kỹ năng thực hành'
               WHEN 'TEAMWORK' THEN 'Kỹ năng mềm'
           END,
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

    SELECT id INTO v_general_tpl_id FROM evaluation_templates WHERE name = 'Đánh giá Thực tập sinh IOC – 4 nhóm năng lực' LIMIT 1;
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

    SELECT id INTO v_fe_tpl_id FROM evaluation_templates WHERE name = 'Frontend / Mobile – Thực tập' LIMIT 1;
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
