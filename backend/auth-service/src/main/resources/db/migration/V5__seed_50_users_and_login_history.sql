-- =============================================================================
-- V5: CREATE LOGIN HISTORIES TABLE & INDEXES FOR AUTH SERVICE
-- (Seed data is intentionally excluded from automatic Flyway startup;
--  run infra/seed/01_seed_auth_db.sql manually when sample accounts are needed.)
-- =============================================================================

-- 1. Bảng lịch sử đăng nhập (Login History)
CREATE TABLE IF NOT EXISTS login_histories (
    id UUID PRIMARY KEY,
    user_id UUID,
    email VARCHAR(255) NOT NULL,
    ip_address VARCHAR(50),
    user_agent VARCHAR(500),
    status VARCHAR(20) NOT NULL,
    failure_reason VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

-- Gỡ bỏ ràng buộc foreign key (nếu bảng đã tồn tại từ trước) để tránh lỗi khóa ngoại 23503
ALTER TABLE login_histories DROP CONSTRAINT IF EXISTS login_histories_user_id_fkey;

CREATE INDEX IF NOT EXISTS idx_login_histories_email ON login_histories(email);
CREATE INDEX IF NOT EXISTS idx_login_histories_user_id ON login_histories(user_id);
CREATE INDEX IF NOT EXISTS idx_login_histories_created_at ON login_histories(created_at DESC);
