CREATE INDEX IF NOT EXISTS idx_recruitments_created_at
    ON recruitments (created_at);

CREATE INDEX IF NOT EXISTS idx_recruitments_company_created_at
    ON recruitments (company_id, created_at);

CREATE INDEX IF NOT EXISTS idx_recruitment_history_status_created_at
    ON recruitment_status_history (to_status, created_at);
