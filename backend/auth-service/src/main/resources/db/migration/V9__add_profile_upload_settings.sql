INSERT INTO system_settings (setting_key, setting_value, category, description, updated_at)
VALUES
    ('profile.max_certificate_size_mb', '{"value":5}', 'PROFILE', 'Giới hạn dung lượng tối đa cho chứng chỉ / tài liệu hồ sơ (MB, từ 1 đến 10)', CURRENT_TIMESTAMP),
    ('profile.max_avatar_size_mb', '{"value":2}', 'PROFILE', 'Giới hạn dung lượng tối đa cho ảnh đại diện ứng viên (MB, từ 1 đến 10)', CURRENT_TIMESTAMP)
ON CONFLICT (setting_key) DO NOTHING;
