-- =============================================================================
-- Assessment DB V3: Score Weights, Adjustments & Composite Scores
-- =============================================================================

CREATE TABLE IF NOT EXISTS score_weights (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    source VARCHAR(20) NOT NULL UNIQUE CHECK (source IN ('LMS', 'EXAM', 'INTERNSHIP', 'MENTOR')),
    weight NUMERIC(5,2) NOT NULL CHECK (weight >= 0 AND weight <= 100),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_by UUID
);

INSERT INTO score_weights (source, weight, updated_at, updated_by) VALUES
    ('LMS', 25.00, transaction_timestamp(), NULL),
    ('EXAM', 25.00, transaction_timestamp(), NULL),
    ('INTERNSHIP', 25.00, transaction_timestamp(), NULL),
    ('MENTOR', 25.00, transaction_timestamp(), NULL)
ON CONFLICT (source) DO NOTHING;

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
