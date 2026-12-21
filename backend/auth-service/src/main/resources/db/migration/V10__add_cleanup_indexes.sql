-- AUTH-14: Indexes for scheduled cleanup of expired SSO tickets and password reset tokens
CREATE INDEX IF NOT EXISTS idx_used_sso_tickets_used_at ON used_sso_tickets (used_at);
CREATE INDEX IF NOT EXISTS idx_password_reset_tokens_expires_at ON password_reset_tokens (expires_at);
