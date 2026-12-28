INSERT INTO system_settings (setting_key, setting_value, category, description, updated_at)
VALUES
    ('profile.contact_request_cooldown_days', '{"value":1}', 'PROFILE', 'Thời gian chờ (ngày) trước khi doanh nghiệp được gửi lại yêu cầu mở liên hệ sau khi bị ứng viên từ chối (0 = không giới hạn, mặc định 1 ngày, tối đa 30 ngày)', CURRENT_TIMESTAMP)
ON CONFLICT (setting_key) DO NOTHING;
