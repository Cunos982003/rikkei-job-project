-- ==============================================================================
-- V7__system_announcement_version.sql
-- M3-09: Bổ sung optimistic locking (@Version) cho system_announcements
-- ==============================================================================

ALTER TABLE system_announcements
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
