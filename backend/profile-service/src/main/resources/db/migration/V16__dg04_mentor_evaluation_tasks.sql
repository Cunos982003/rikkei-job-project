-- ============================================================================
-- DG-04: Mentor Evaluation Tasks Index & Batch ID Alignment
-- ============================================================================

CREATE INDEX IF NOT EXISTS idx_evaluations_mentor_status
    ON evaluations(mentor_id, status);

ALTER TABLE evaluations
    ALTER COLUMN batch_id TYPE VARCHAR(100) USING batch_id::text;

CREATE INDEX IF NOT EXISTS idx_internships_mentor_email_lower
    ON internships(LOWER(mentor_email));
