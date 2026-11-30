-- =============================================================================
-- V4__ai_draft_usage.sql : SEPARATE DAILY QUOTA (30 REQ/DAY/USER) FOR AI CV DRAFTS
-- =============================================================================

CREATE TABLE IF NOT EXISTS ai_draft_usage (
    user_id UUID NOT NULL,
    date DATE NOT NULL,
    count INT NOT NULL DEFAULT 0,
    PRIMARY KEY (user_id, date)
);
