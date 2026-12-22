-- Bilateral 2-way Private JD Proposal handshake (HR <-> Staff)
-- Allows HR to propose JD first without Mentor/Batch, keeps negotiation on proposal until final confirmation creates Job.

ALTER TABLE internal_internship_proposals ALTER COLUMN mentor_id DROP NOT NULL;
ALTER TABLE internal_internship_proposals ALTER COLUMN mentor_email DROP NOT NULL;
ALTER TABLE internal_internship_proposals ALTER COLUMN ioc_batch_id DROP NOT NULL;

ALTER TABLE internal_internship_proposals
    ADD COLUMN IF NOT EXISTS awaiting_party VARCHAR(20),
    ADD COLUMN IF NOT EXISTS last_updated_by_role VARCHAR(20),
    ADD COLUMN IF NOT EXISTS revision_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS jd_draft_json TEXT,
    ADD COLUMN IF NOT EXISTS evaluation_template_id UUID,
    ADD COLUMN IF NOT EXISTS evaluation_template_name VARCHAR(200);

UPDATE internal_internship_proposals
SET awaiting_party = CASE
        WHEN created_by_role = 'STAFF' AND COALESCE(hr_modified, FALSE) = FALSE THEN 'HR'
        WHEN created_by_role = 'STAFF' AND COALESCE(hr_modified, FALSE) = TRUE THEN 'STAFF'
        WHEN created_by_role = 'HR' THEN 'STAFF'
        ELSE 'HR'
    END,
    last_updated_by_role = CASE
        WHEN created_by_role = 'STAFF' AND COALESCE(hr_modified, FALSE) = TRUE THEN 'HR'
        WHEN created_by_role = 'STAFF' THEN 'STAFF'
        WHEN created_by_role = 'HR' THEN 'HR'
        ELSE 'MENTOR'
    END
WHERE awaiting_party IS NULL
  AND status IN ('PENDING', 'IN_DISCUSSION');
