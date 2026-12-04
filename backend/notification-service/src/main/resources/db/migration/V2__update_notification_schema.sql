-- ==============================================================================
-- V2__update_notification_schema.sql: Mở rộng trường thông báo & dọn constraint legacy
-- ==============================================================================

-- 1. Bổ sung các cột theo JPA Entity mới (Notification.java) nếu chưa tồn tại
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS user_id VARCHAR(100);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS recipient_role VARCHAR(50);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS action_url VARCHAR(500);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS metadata TEXT;
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS type VARCHAR(50);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS title VARCHAR(255);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS body TEXT;
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS read_at TIMESTAMPTZ;
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ DEFAULT now();

-- 2. Xử lý đồng bộ dữ liệu và loại bỏ ràng buộc NOT NULL của các cột legacy
DO $$
DECLARE
    rec RECORD;
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'customer_id'
    ) THEN
        EXECUTE 'UPDATE notifications SET user_id = customer_id::text WHERE user_id IS NULL';
        ALTER TABLE notifications ALTER COLUMN customer_id DROP NOT NULL;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'user_id'
    ) THEN
        ALTER TABLE notifications ALTER COLUMN user_id TYPE VARCHAR(100);
    END IF;

    FOR rec IN
        SELECT column_name
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'notifications'
          AND is_nullable = 'NO'
          AND column_name NOT IN ('id', 'user_id', 'type', 'title', 'body', 'created_at')
    LOOP
        EXECUTE format('ALTER TABLE notifications ALTER COLUMN %I DROP NOT NULL', rec.column_name);
    END LOOP;
END $$;

-- 3. Tạo các chỉ mục tối ưu truy vấn theo user_id và created_at
CREATE INDEX IF NOT EXISTS idx_notifications_user_created ON notifications(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread ON notifications(user_id, read_at) WHERE read_at IS NULL;
