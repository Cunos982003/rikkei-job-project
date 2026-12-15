-- ============================================================================
-- DG-03: Composite Competency Scores, Manual Score Adjustments & Badge Rules
-- ============================================================================

-- 1. Manual score adjustments by ADMIN (sticky until removed_at is set)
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

-- 2. Candidate composite competency scores (separate table to keep candidate_profiles untouched)
CREATE TABLE IF NOT EXISTS candidate_composite_scores (
    user_id UUID PRIMARY KEY,
    overall_score SMALLINT NOT NULL DEFAULT 0 CHECK (overall_score BETWEEN 0 AND 100),
    level VARCHAR(20) NOT NULL CHECK (level IN ('Cơ bản', 'Khá', 'Vững', 'Nâng cao')),
    verified_skill_count INT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

-- 3. Extend badge_rules with name, icon, description, flexible rule_json and nullable skill_id/min_score
ALTER TABLE badge_rules
    ADD COLUMN IF NOT EXISTS name VARCHAR(150),
    ADD COLUMN IF NOT EXISTS icon VARCHAR(50),
    ADD COLUMN IF NOT EXISTS description TEXT,
    ADD COLUMN IF NOT EXISTS rule_json TEXT;

ALTER TABLE badge_rules
    ALTER COLUMN min_score DROP NOT NULL;

-- Backfill/seed core DG-03 badge rules (preserve any existing custom rows)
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

-- 4. Allow SCORE_ADJUSTMENT entity in change_logs
ALTER TABLE change_logs DROP CONSTRAINT IF EXISTS change_logs_entity_check;
ALTER TABLE change_logs ADD CONSTRAINT change_logs_entity_check
    CHECK (entity IN ('PROFILE', 'EVIDENCE', 'SKILL', 'TEMPLATE', 'WEIGHT', 'SCORE_ADJUSTMENT'));
