ALTER TABLE evaluation_links
    ALTER COLUMN batch_id TYPE VARCHAR(120) USING batch_id::text,
    ADD COLUMN IF NOT EXISTS lms_user_id VARCHAR(120);
