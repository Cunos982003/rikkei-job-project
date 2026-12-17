-- Link private/internship JDs optionally to the evaluation template selected from their IOC batch
ALTER TABLE jobs
    ADD COLUMN IF NOT EXISTS evaluation_template_id UUID;

ALTER TABLE jobs
    ADD COLUMN IF NOT EXISTS evaluation_template_name VARCHAR(200);
