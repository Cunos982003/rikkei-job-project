-- ==============================================================================
-- V7__add_version_and_unique_open_reports.sql:
--   - Thêm cột version cho optimistic locking trên evidence_reports & violation_reports
--   - Ngăn race condition tạo trùng đơn báo sai / báo cáo vi phạm đang mở
-- Lưu ý: nếu môi trường có sẵn bản ghi mở trùng lặp, cần xử lý thủ công trước khi chạy index.
-- ==============================================================================

ALTER TABLE evidence_reports
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE violation_reports
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

CREATE UNIQUE INDEX IF NOT EXISTS uq_evidence_reports_active_per_user
    ON evidence_reports (evidence_id, user_id)
    WHERE status IN ('OPEN', 'FORWARDED_TO_MENTOR');

CREATE UNIQUE INDEX IF NOT EXISTS uq_violation_reports_active_per_reporter
    ON violation_reports (target_type, target_id, reporter_id)
    WHERE status = 'OPEN' AND reporter_id IS NOT NULL;

