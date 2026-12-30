-- =============================================================================
-- V10__ai_practice_usage.sql : IMMUTABLE DAILY QUOTA FOR AI INTERVIEW PRACTICE
-- =============================================================================

CREATE TABLE IF NOT EXISTS ai_practice_usage (
    user_id UUID NOT NULL,
    date DATE NOT NULL,
    count INT NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, date)
);
