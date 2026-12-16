-- =============================================================================
-- Assessment DB V7: Candidate Self-Assessments (DG-02)
-- =============================================================================

CREATE TABLE IF NOT EXISTS self_assessments (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    user_id UUID NOT NULL,
    template_id UUID NOT NULL REFERENCES evaluation_templates(id),
    submitted_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_self_assessments_user_submitted
    ON self_assessments(user_id, submitted_at DESC);

CREATE INDEX IF NOT EXISTS idx_self_assessments_template
    ON self_assessments(template_id);

CREATE TABLE IF NOT EXISTS self_assessment_scores (
    assessment_id UUID NOT NULL REFERENCES self_assessments(id) ON DELETE CASCADE,
    skill_id UUID NOT NULL REFERENCES skills(id),
    score SMALLINT NOT NULL CHECK (score BETWEEN 0 AND 100),
    note TEXT,
    PRIMARY KEY (assessment_id, skill_id)
);

CREATE INDEX IF NOT EXISTS idx_self_assessment_scores_skill
    ON self_assessment_scores(skill_id);
