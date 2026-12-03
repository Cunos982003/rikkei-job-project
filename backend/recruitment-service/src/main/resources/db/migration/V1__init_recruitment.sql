-- ==============================================================================
-- V1__init_recruitment.sql: Partner portal & tuyển dụng (Schema DDL only)
-- ==============================================================================

-- 1. Tài khoản đối tác doanh nghiệp
CREATE TABLE IF NOT EXISTS partner_accounts (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    full_name VARCHAR(255),
    must_change_password BOOLEAN NOT NULL DEFAULT TRUE,
    failed_attempts INT NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 2. Danh sách quan tâm (shortlist)
CREATE TABLE IF NOT EXISTS shortlists (
    company_id UUID NOT NULL,
    user_id UUID NOT NULL,
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (company_id, user_id)
);

-- 3. Yêu cầu phỏng vấn
CREATE TABLE IF NOT EXISTS interview_requests (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    account_id UUID,
    user_id UUID NOT NULL,
    position VARCHAR(255) NOT NULL,
    proposed_time TIMESTAMPTZ,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'CONTACT_OPENED', 'REJECTED', 'INTERVIEWED', 'CLOSED')),
    result VARCHAR(20) CHECK (result IN ('HIRED', 'NOT_HIRED')),
    handled_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (company_id, user_id, position)
);

CREATE INDEX IF NOT EXISTS idx_interview_requests_company ON interview_requests(company_id);
CREATE INDEX IF NOT EXISTS idx_interview_requests_user ON interview_requests(user_id);

-- 4. Lịch sử trạng thái yêu cầu phỏng vấn
CREATE TABLE IF NOT EXISTS interview_request_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    request_id UUID NOT NULL REFERENCES interview_requests(id) ON DELETE CASCADE,
    status_from VARCHAR(30),
    status_to VARCHAR(30) NOT NULL,
    actor_id UUID,
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_interview_request_history_request ON interview_request_history(request_id);

-- 5. Cấp quyền liên hệ (mỗi yêu cầu được duyệt tạo 1 dòng)
CREATE TABLE IF NOT EXISTS contact_grants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    request_id UUID NOT NULL UNIQUE REFERENCES interview_requests(id) ON DELETE CASCADE,
    company_id UUID NOT NULL,
    user_id UUID NOT NULL,
    granted_by UUID,
    granted_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_contact_grants_company ON contact_grants(company_id);
CREATE INDEX IF NOT EXISTS idx_contact_grants_user ON contact_grants(user_id);

-- 6. Nhật ký truy cập hồ sơ (giới hạn xem/tải hàng loạt)
CREATE TABLE IF NOT EXISTS profile_access_logs (
    id BIGSERIAL PRIMARY KEY,
    account_id UUID NOT NULL,
    user_id UUID NOT NULL,
    access_type VARCHAR(20) NOT NULL CHECK (access_type IN ('VIEW', 'DOWNLOAD_PDF')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_profile_access_logs_account ON profile_access_logs(account_id, access_type, created_at);
