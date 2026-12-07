-- Enforce at DB level that a candidate can have at most one non-withdrawn recruitment per job (6 = WITHDRAWN).
CREATE UNIQUE INDEX IF NOT EXISTS uk_recruitments_active_job_user
ON recruitments(job_id, user_id)
WHERE status <> 6;
