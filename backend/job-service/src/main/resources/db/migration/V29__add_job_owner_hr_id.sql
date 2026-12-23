-- Phân quyền sở hữu JD Nội bộ (Private) theo tài khoản HR phụ trách
ALTER TABLE jobs
    ADD COLUMN IF NOT EXISTS owner_hr_id UUID;

CREATE INDEX IF NOT EXISTS idx_jobs_company_visibility_owner_hr
    ON jobs (company_id, visibility, owner_hr_id);

-- Backfill từ đề xuất thực tập nội bộ liên kết (ưu tiên target_hr_id, sau đó created_by_user_id nếu đề xuất do HR tạo)
UPDATE jobs j
SET owner_hr_id = COALESCE(
    p.target_hr_id,
    CASE
        WHEN UPPER(COALESCE(p.created_by_role, '')) = 'HR' THEN p.created_by_user_id
        ELSE NULL
    END,
    CASE
        WHEN j.created_by ~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'
             AND UPPER(COALESCE(p.created_by_role, '')) <> 'STAFF'
        THEN CAST(j.created_by AS UUID)
        ELSE NULL
    END
)
FROM internal_internship_proposals p
WHERE j.proposal_id = p.id
  AND j.owner_hr_id IS NULL;

-- Backfill các JD tạo trực tiếp bởi HR (created_by lưu UUID tài khoản HR)
UPDATE jobs j
SET owner_hr_id = CAST(j.created_by AS UUID)
WHERE j.owner_hr_id IS NULL
  AND j.created_by ~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$';
