-- ============================================================================
-- TT-01: Ensure PM skill_mappings exist for IOC internship topic mapping
-- ============================================================================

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
