-- ==============================================================================
-- V28__contact_requests_lock_and_version.sql
-- M2-09: Chống race condition gửi trùng yêu cầu mở liên hệ PII (partial unique index + @Version)
-- ==============================================================================

ALTER TABLE contact_requests
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

WITH ranked_pending AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY hr_id, user_id ORDER BY created_at DESC, id DESC) AS rn
    FROM contact_requests
    WHERE status = 'PENDING'
      AND hr_id IS NOT NULL
)
UPDATE contact_requests cr
SET status = 'REJECTED',
    reject_reason = COALESCE(cr.reject_reason, 'Tự động đóng bản ghi trùng lặp khi chuẩn hóa dữ liệu'),
    updated_at = CURRENT_TIMESTAMP
FROM ranked_pending rp
WHERE cr.id = rp.id
  AND rp.rn > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uq_contact_requests_hr_user_pending
    ON contact_requests (hr_id, user_id)
    WHERE status = 'PENDING' AND hr_id IS NOT NULL;
