-- Persist requesting HR user_id and staff rejection reason on contact_requests for notification routing
ALTER TABLE contact_requests ADD COLUMN IF NOT EXISTS hr_id UUID;
ALTER TABLE contact_requests ADD COLUMN IF NOT EXISTS reject_reason TEXT;
CREATE INDEX IF NOT EXISTS idx_contact_requests_hr ON contact_requests(hr_id);
