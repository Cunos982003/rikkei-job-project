-- ==============================================================================
-- V4__add_board_index.sql: Add composite index for Kanban board query
-- ==============================================================================

-- Add composite index for board query (group by status per job)
CREATE INDEX IF NOT EXISTS idx_recruitments_job_status ON recruitments(job_id, status);