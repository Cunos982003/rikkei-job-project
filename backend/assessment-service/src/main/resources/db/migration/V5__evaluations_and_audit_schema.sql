-- =============================================================================
-- Assessment DB V5: Evaluations (DG-01/DG-04) & Immutable Admin Change Logs
-- =============================================================================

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

CREATE INDEX IF NOT EXISTS idx_evaluation_templates_name ON evaluation_templates(name);
CREATE INDEX IF NOT EXISTS idx_evaluation_templates_context_active ON evaluation_templates(context, active);

CREATE TABLE IF NOT EXISTS evaluation_criteria (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id UUID NOT NULL REFERENCES evaluation_templates(id) ON DELETE CASCADE,
    skill_id UUID NOT NULL REFERENCES skills(id),
    category VARCHAR(80),
    description TEXT,
    weight NUMERIC(5,2) NOT NULL CHECK (weight > 0 AND weight <= 100),
    min_score SMALLINT NOT NULL DEFAULT 0 CHECK (min_score >= 0 AND min_score <= 100),
    required BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    UNIQUE (template_id, skill_id)
);

CREATE INDEX IF NOT EXISTS idx_evaluation_criteria_template ON evaluation_criteria(template_id);
CREATE INDEX IF NOT EXISTS idx_evaluation_criteria_skill ON evaluation_criteria(skill_id);

CREATE TABLE IF NOT EXISTS evaluations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id UUID NOT NULL REFERENCES evaluation_templates(id),
    user_id UUID NOT NULL,
    mentor_id UUID NOT NULL,
    context VARCHAR(20) NOT NULL CHECK (context IN ('INTERNSHIP', 'INTERVIEW')),
    batch_id VARCHAR(100),
    interview_round_id UUID,
    period_label VARCHAR(120),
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

CREATE TABLE IF NOT EXISTS evaluation_scores (
    evaluation_id UUID NOT NULL REFERENCES evaluations(id) ON DELETE CASCADE,
    criterion_id UUID NOT NULL REFERENCES evaluation_criteria(id),
    score SMALLINT NOT NULL CHECK (score BETWEEN 0 AND 100),
    comment TEXT,
    PRIMARY KEY (evaluation_id, criterion_id)
);

CREATE INDEX IF NOT EXISTS idx_evaluation_scores_criterion ON evaluation_scores(criterion_id);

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
