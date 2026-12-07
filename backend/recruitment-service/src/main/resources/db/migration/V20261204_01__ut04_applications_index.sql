-- UT-04: Composite index for Kanban board query optimization
-- Single query with GROUP BY needs index on (job_id, status)

CREATE INDEX IF NOT EXISTS idx_recruitments_job_status
ON recruitments(job_id, status);

-- Verify index was created
-- \d recruitments