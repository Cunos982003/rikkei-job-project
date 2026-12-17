-- V8: Dual-mode evaluations (TEMPLATE | JD_SKILL) & JD skill scores snapshot table

ALTER TABLE evaluations
    ALTER COLUMN template_id DROP NOT NULL;

ALTER TABLE evaluations
    ADD COLUMN IF NOT EXISTS evaluation_mode VARCHAR(20) NOT NULL DEFAULT 'TEMPLATE',
    ADD COLUMN IF NOT EXISTS job_id UUID,
    ADD COLUMN IF NOT EXISTS job_title_snapshot VARCHAR(255),
    ADD COLUMN IF NOT EXISTS company_name_snapshot VARCHAR(255),
    ADD COLUMN IF NOT EXISTS job_visibility_snapshot VARCHAR(20);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_evaluations_mode') THEN
        ALTER TABLE evaluations ADD CONSTRAINT chk_evaluations_mode
            CHECK (evaluation_mode IN ('TEMPLATE', 'JD_SKILL'));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_evaluations_mode_target') THEN
        ALTER TABLE evaluations ADD CONSTRAINT chk_evaluations_mode_target
            CHECK (
                (evaluation_mode = 'TEMPLATE' AND template_id IS NOT NULL)
                OR (evaluation_mode = 'JD_SKILL' AND job_id IS NOT NULL)
            );
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_evaluations_mentor_user_job
    ON evaluations (mentor_id, user_id, job_id, batch_id) WHERE job_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_evaluations_user_submitted_mode
    ON evaluations (user_id, status, evaluation_mode);

CREATE TABLE IF NOT EXISTS evaluation_jd_skill_scores (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evaluation_id UUID NOT NULL REFERENCES evaluations(id) ON DELETE CASCADE,
    skill_id UUID REFERENCES skills(id),
    job_skill_ref VARCHAR(64) NOT NULL,
    skill_code VARCHAR(64),
    skill_name VARCHAR(150) NOT NULL,
    required BOOLEAN NOT NULL DEFAULT TRUE,
    min_score SMALLINT NOT NULL DEFAULT 0,
    weight NUMERIC(5,2) NOT NULL DEFAULT 1.00,
    score SMALLINT NOT NULL CHECK (score BETWEEN 0 AND 100),
    comment TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_eval_jd_skill UNIQUE (evaluation_id, job_skill_ref)
);

CREATE INDEX IF NOT EXISTS idx_eval_jd_skill_scores_eval
    ON evaluation_jd_skill_scores (evaluation_id);
