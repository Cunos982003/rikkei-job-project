-- =============================================================================
-- V5__ai_governance.sql : AI GOVERNANCE (CONFIG & LOGS)
-- =============================================================================

CREATE TABLE IF NOT EXISTS ai_config (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider VARCHAR(32) NOT NULL DEFAULT 'mock',
    model VARCHAR(120) NOT NULL DEFAULT 'mock-default',
    temperature DOUBLE PRECISION NOT NULL DEFAULT 0.7,
    max_tokens INT NOT NULL DEFAULT 1024,
    daily_limit_per_user INT NOT NULL DEFAULT 30,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO ai_config (id, provider, model, temperature, max_tokens, daily_limit_per_user, enabled, updated_at)
VALUES ('00000000-0000-0000-0000-000000000001', 'mock', 'mock-default', 0.7, 1024, 30, TRUE, NOW())
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS ai_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID,
    feature VARCHAR(20) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    model VARCHAR(120) NOT NULL,
    prompt_masked TEXT NOT NULL,
    response TEXT,
    tokens_in INT NOT NULL DEFAULT 0,
    tokens_out INT NOT NULL DEFAULT 0,
    latency_ms BIGINT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ai_logs_created_at ON ai_logs(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_ai_logs_feature_status ON ai_logs(feature, status);
CREATE INDEX IF NOT EXISTS idx_ai_logs_user_created ON ai_logs(user_id, created_at DESC);
