ALTER TABLE internship_placements
    ADD COLUMN IF NOT EXISTS completed_by UUID,
    ADD COLUMN IF NOT EXISTS completed_at TIMESTAMPTZ;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_internship_placements_status') THEN
        ALTER TABLE internship_placements
            ADD CONSTRAINT chk_internship_placements_status
            CHECK (status IN ('PLACED', 'COMPLETED', 'CANCELLED'));
    END IF;
END $$;

-- Nếu dữ liệu cũ có user đang giữ > 1 bản ghi PLACED, giữ bản mới nhất và chuyển các bản cũ sang CANCELLED
WITH ranked_active AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY placed_at DESC, id DESC) AS rn
    FROM internship_placements
    WHERE status = 'PLACED'
)
UPDATE internship_placements p
SET status = 'CANCELLED',
    cancelled_at = COALESCE(p.cancelled_at, NOW())
FROM ranked_active r
WHERE p.id = r.id
  AND r.rn > 1;

-- Đảm bảo mỗi ứng viên chỉ có tối đa 1 vị trí thực tập đang hoạt động (PLACED) tại một thời điểm
CREATE UNIQUE INDEX IF NOT EXISTS uq_internship_placements_active_user
    ON internship_placements (user_id)
    WHERE status = 'PLACED';
