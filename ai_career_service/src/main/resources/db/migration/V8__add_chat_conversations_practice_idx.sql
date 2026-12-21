-- =============================================================================
-- V8__add_chat_conversations_practice_idx.sql : Index FK chat_conversations(practice_id)
-- =============================================================================

CREATE INDEX IF NOT EXISTS idx_chat_conversations_practice_id ON chat_conversations(practice_id);
