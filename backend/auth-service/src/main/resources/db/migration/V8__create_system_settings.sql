CREATE TABLE IF NOT EXISTS system_settings (
    setting_key VARCHAR(100) PRIMARY KEY,
    setting_value TEXT NOT NULL,
    category VARCHAR(50) NOT NULL,
    description VARCHAR(500),
    updated_by UUID,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO system_settings (setting_key, setting_value, category, description, updated_at)
VALUES
    ('ai.chat_daily_limit', '{"value":30}', 'QUOTA', 'Giới hạn số lượt chat AI mỗi ngày của ứng viên', CURRENT_TIMESTAMP),
    ('ai.cv_draft_daily_limit', '{"value":30}', 'QUOTA', 'Giới hạn số lượt AI hỗ trợ viết CV mỗi ngày', CURRENT_TIMESTAMP),
    ('interview.max_expirations_before_auto_reject', '{"value":3}', 'RECRUITMENT', 'Số lần quá hạn phản hồi lịch phỏng vấn tối đa trước khi tự động từ chối đơn', CURRENT_TIMESTAMP),
    ('interview.confirmation_deadline_hours', '{"value":2}', 'RECRUITMENT', 'Số giờ trước buổi phỏng vấn ứng viên bắt buộc phải xác nhận tham gia', CURRENT_TIMESTAMP),
    ('offer.default_response_days', '{"value":7}', 'RECRUITMENT', 'Số ngày mặc định ứng viên phản hồi thư mời nhận việc (Offer)', CURRENT_TIMESTAMP),
    ('system.maintenance_mode', '{"enabled":false,"message":"Hệ thống đang bảo trì, vui lòng quay lại sau."}', 'MAINTENANCE', 'Chế độ bảo trì toàn hệ thống (vẫn cho phép Admin truy cập)', CURRENT_TIMESTAMP),
    ('feature.flags', '{"aiInterviewPractice":true,"interviewRecording":true,"autoRejectUnconfirmedInterview":true}', 'FEATURE_FLAGS', 'Cờ bật/tắt các tính năng vận hành trên nền tảng', CURRENT_TIMESTAMP)
ON CONFLICT (setting_key) DO NOTHING;
