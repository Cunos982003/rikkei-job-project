-- =============================================================================
-- Assessment DB V4: Badge Rules & Profile Badges
-- =============================================================================

CREATE TABLE IF NOT EXISTS badge_rules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(150),
    icon VARCHAR(50),
    description TEXT,
    skill_id UUID REFERENCES skills(id),
    min_score NUMERIC(5,2) CHECK (min_score IS NULL OR (min_score >= 0 AND min_score <= 100)),
    need_internship_task BOOLEAN NOT NULL DEFAULT FALSE,
    rule_json TEXT
);

CREATE TABLE IF NOT EXISTS profile_badges (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    badge_rule_id UUID NOT NULL REFERENCES badge_rules(id),
    granted_type VARCHAR(10) NOT NULL CHECK (granted_type IN ('AUTO', 'MANUAL')),
    granted_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    revoked_at TIMESTAMPTZ,
    grant_reason TEXT,
    grant_admin_id UUID,
    revoke_reason TEXT,
    revoke_admin_id UUID
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_profile_badges_active
    ON profile_badges(user_id, badge_rule_id)
    WHERE revoked_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_profile_badges_user_id
    ON profile_badges(user_id);

CREATE INDEX IF NOT EXISTS idx_profile_badges_history
    ON profile_badges(user_id, granted_at DESC);

CREATE INDEX IF NOT EXISTS idx_profile_badges_admin
    ON profile_badges(grant_admin_id, revoke_admin_id);
