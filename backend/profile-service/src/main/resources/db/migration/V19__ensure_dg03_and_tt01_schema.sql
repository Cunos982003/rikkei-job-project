-- ============================================================================
-- V19: Ensure DG-03 schema/seed and TT-01 PM skill_mappings exist idempotently.
-- Context: Environments that had already applied V17 as TT-01 before V17 was
-- reassigned to DG-03 (and TT-01 moved to V18) skipped V17 because version 17
-- was already recorded in flyway_schema_history.
-- ============================================================================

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

ALTER TABLE badge_rules
    ADD COLUMN IF NOT EXISTS name VARCHAR(150),
    ADD COLUMN IF NOT EXISTS icon VARCHAR(50),
    ADD COLUMN IF NOT EXISTS description TEXT,
    ADD COLUMN IF NOT EXISTS rule_json TEXT;

ALTER TABLE badge_rules
    ALTER COLUMN min_score DROP NOT NULL;

ALTER TABLE profile_badges
    DROP CONSTRAINT IF EXISTS profile_badges_user_id_badge_rule_id_key;

ALTER TABLE profile_badges
    ADD COLUMN IF NOT EXISTS grant_reason TEXT,
    ADD COLUMN IF NOT EXISTS grant_admin_id UUID,
    ADD COLUMN IF NOT EXISTS revoke_reason TEXT,
    ADD COLUMN IF NOT EXISTS revoke_admin_id UUID;

CREATE UNIQUE INDEX IF NOT EXISTS uq_profile_badges_active
    ON profile_badges(user_id, badge_rule_id)
    WHERE revoked_at IS NULL;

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

ALTER TABLE change_logs DROP CONSTRAINT IF EXISTS change_logs_entity_check;
ALTER TABLE change_logs ADD CONSTRAINT change_logs_entity_check
    CHECK (entity IN ('PROFILE', 'EVIDENCE', 'SKILL', 'TEMPLATE', 'WEIGHT', 'SCORE_ADJUSTMENT'));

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
