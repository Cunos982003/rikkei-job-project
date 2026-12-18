-- Track whether HR modified a Staff-originated Private JD proposal before submission.
-- If unmodified, HR can accept & activate immediately; if modified, submission returns to Staff for approval.

ALTER TABLE internal_internship_proposals
    ADD COLUMN IF NOT EXISTS hr_modified BOOLEAN NOT NULL DEFAULT FALSE;
