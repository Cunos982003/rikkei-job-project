-- ==============================================================================
-- V20__drop_data_reports.sql
-- Loại bỏ bảng data_reports trùng lặp trên profile-service;
-- toàn bộ luồng báo sai bằng chứng / Thực tập IOC / vi phạm đã hợp nhất về evidence-service.
-- ==============================================================================

DROP TABLE IF EXISTS data_reports;
