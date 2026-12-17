-- Batch-scoped evaluation templates for IOC internship batches
ALTER TABLE evaluation_templates
    ADD COLUMN IF NOT EXISTS batch_id VARCHAR(100);

ALTER TABLE evaluation_templates
    ADD COLUMN IF NOT EXISTS batch_name VARCHAR(200);

CREATE INDEX IF NOT EXISTS idx_evaluation_templates_batch_id
    ON evaluation_templates(batch_id);
