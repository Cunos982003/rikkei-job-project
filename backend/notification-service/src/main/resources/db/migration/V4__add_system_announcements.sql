-- ==============================================================================
-- V4__add_system_announcements.sql: Bảng thông báo toàn hệ thống (System Announcements)
-- AD-02: Hỗ trợ admin gửi thông báo đến nhóm role (CANDIDATE, HR, MENTOR, STAFF, ADMIN)
-- ==============================================================================

CREATE TABLE IF NOT EXISTS system_announcements (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    title VARCHAR(255) NOT NULL,
    content TEXT NOT NULL,
    target_roles TEXT NOT NULL,          -- CSV: CANDIDATE,HR,MENTOR,STAFF,ADMIN (empty = ALL)
    created_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    recipient_count INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',  -- DRAFT, SENDING, SENT, FAILED
    sent_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    error_message TEXT
);

CREATE INDEX IF NOT EXISTS idx_system_announcements_created_at ON system_announcements(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_system_announcements_status ON system_announcements(status);
CREATE INDEX IF NOT EXISTS idx_system_announcements_created_by ON system_announcements(created_by);

-- View để preview số lượng recipients theo role (dùng cho endpoint preview-recipients)
-- Lưu ý: Cần sync với auth-service user table hoặc dùng function
COMMENT ON TABLE system_announcements IS 'Thông báo toàn hệ thống gửi đến user theo role';
COMMENT ON COLUMN system_announcements.target_roles IS 'Danh sách role cách nhau bởi dấu phẩy, rỗng = gửi tất cả';
COMMENT ON COLUMN system_announcements.status IS 'Trạng thái: DRAFT, SENDING, SENT, FAILED';