-- NOTI-08: Drop duplicate idx_notifications_user_id (duplicates V2 idx_notifications_user_created)
-- NOTI-03: Partial index to recover stuck SENDING announcements quickly
DROP INDEX IF EXISTS idx_notifications_user_id;

CREATE INDEX IF NOT EXISTS idx_system_announcements_status_sent_at
    ON system_announcements (status, sent_at)
    WHERE status = 'SENDING';
