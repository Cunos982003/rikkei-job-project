-- AUD-04: Index created_at DESC for time-range summary and log listing queries
CREATE INDEX IF NOT EXISTS idx_audit_logs_created_at_desc ON audit_logs (created_at DESC);
