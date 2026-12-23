ALTER TABLE interview_rounds
    ADD COLUMN IF NOT EXISTS score_edit_count INTEGER NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS interview_round_score_edits (
    id UUID PRIMARY KEY,
    round_id UUID NOT NULL REFERENCES interview_rounds(id) ON DELETE CASCADE,
    recruitment_id UUID NOT NULL,
    previous_result VARCHAR(32) NOT NULL,
    previous_score INTEGER NULL,
    previous_note TEXT NULL,
    new_result VARCHAR(32) NOT NULL,
    new_score INTEGER NULL,
    new_note TEXT NULL,
    edit_reason TEXT NOT NULL,
    edited_by UUID NULL,
    edited_by_email VARCHAR(255) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_interview_round_score_edits_round_created
    ON interview_round_score_edits (round_id, created_at DESC);
