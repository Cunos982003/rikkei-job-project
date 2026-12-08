-- HS-04: Optional per-CV personal info override (falls back to candidate_profiles when NULL)
ALTER TABLE cvs
    ADD COLUMN IF NOT EXISTS header_json JSONB;
