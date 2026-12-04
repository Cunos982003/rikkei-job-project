-- =============================================================================
-- 09_seed_contact_access_control.sql : UT-03 Contact Access Control Seed Data
-- =============================================================================

CREATE TABLE IF NOT EXISTS contact_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL,
    user_id UUID NOT NULL,
    job_id UUID,
    reason TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reviewed_by UUID,
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE TABLE IF NOT EXISTS contact_access_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id UUID NOT NULL,
    hr_id UUID NOT NULL,
    user_id UUID NOT NULL,
    via VARCHAR(30) NOT NULL CHECK (via IN ('APPLICATION', 'APPROVED_REQUEST')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_contact_requests_company ON contact_requests(company_id);
CREATE INDEX IF NOT EXISTS idx_contact_requests_user ON contact_requests(user_id);
CREATE INDEX IF NOT EXISTS idx_contact_requests_job ON contact_requests(job_id);
CREATE INDEX IF NOT EXISTS idx_contact_requests_status ON contact_requests(status);
CREATE INDEX IF NOT EXISTS idx_contact_access_logs_company ON contact_access_logs(company_id);
CREATE INDEX IF NOT EXISTS idx_contact_access_logs_hr ON contact_access_logs(hr_id);
CREATE INDEX IF NOT EXISTS idx_contact_access_logs_user ON contact_access_logs(user_id);
CREATE INDEX IF NOT EXISTS idx_contact_access_logs_created ON contact_access_logs(created_at);

DO $$
DECLARE
    v_company_rikkeisoft UUID := '11111111-1111-4111-8111-111111111111';
    v_company_digital UUID := '22222222-2222-4222-8222-222222222222';
    v_company_fpt UUID := '33333333-3333-4333-8333-333333333333';
    v_company_viettel UUID := '44444444-4444-4444-8444-444444444444';
    v_company_vng UUID := '55555555-5555-4555-8555-555555555555';

    v_candidate1 UUID := 'ed854c07-f3eb-48f1-a186-4e7135f54645'; -- candidate1@rikkeijobs.test
    v_candidate2 UUID := '797c5663-386b-4e96-9112-6d3e414b4449'; -- candidate2@rikkeijobs.test
    v_candidate3 UUID := '4a09b051-d7ab-40a5-8322-963ec9ebdbd7'; -- candidate3@rikkeijobs.test
    v_candidate4 UUID := 'f848319f-9e6e-4815-a697-2fe2400fd32f'; -- candidate4@rikkeijobs.test
    v_candidate5 UUID := '6257a31f-e618-4ec1-ad25-67574b41a04e'; -- candidate5@rikkeijobs.test

    v_hr1 UUID := 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25'; -- hr1@rikkeijobs.test
    v_hr2 UUID := '3a69019f-9dbf-468e-be8c-d59b845ca555'; -- hr2@rikkeijobs.test
    v_hr3 UUID := '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee'; -- hr3@rikkeijobs.test
    v_staff1 UUID := 'febb9201-6c38-4ee4-a293-4144ef2c6142'; -- staff1@rikkeijobs.test
    v_staff2 UUID := '11543763-075b-4fac-a197-c106523d1b1a'; -- staff2@rikkeijobs.test
    v_job_id UUID := 'd0000000-0000-4000-8000-000000000001';
BEGIN
    INSERT INTO contact_requests (id, company_id, user_id, job_id, reason, status, reviewed_by, reviewed_at, created_at, updated_at)
    VALUES
        ('91000000-0000-4000-8000-000000000001', v_company_rikkeisoft, v_candidate1, v_job_id, 'Cần liên hệ để mời phỏng vấn vị trí Java Backend', 'APPROVED', v_staff1, NOW() - interval '5 days', NOW() - interval '7 days', NOW() - interval '5 days'),
        ('91000000-0000-4000-8000-000000000002', v_company_rikkeisoft, v_candidate2, v_job_id, 'Hồ sơ phù hợp, muốn trao đổi thêm về dự án', 'PENDING', NULL, NULL, NOW() - interval '2 days', NOW() - interval '2 days'),
        ('91000000-0000-4000-8000-000000000003', v_company_digital, v_candidate3, v_job_id, 'Ứng viên có kỹ năng React phù hợp', 'REJECTED', v_staff2, NOW() - interval '3 days', NOW() - interval '5 days', NOW() - interval '3 days'),
        ('91000000-0000-4000-8000-000000000004', v_company_digital, v_candidate4, v_job_id, 'Mời phỏng vấn vị trí AI Engineer', 'APPROVED', v_staff1, NOW() - interval '1 day', NOW() - interval '3 days', NOW() - interval '1 day'),
        ('91000000-0000-4000-8000-000000000005', v_company_fpt, v_candidate5, v_job_id, 'Xem xét hồ sơ cho vị trí Mobile Developer', 'PENDING', NULL, NULL, NOW() - interval '1 day', NOW() - interval '1 day'),
        ('91000000-0000-4000-8000-000000000006', v_company_viettel, v_candidate1, v_job_id, 'Cần liên hệ gấp về vị trí DevOps', 'APPROVED', v_staff2, NOW() - interval '10 days', NOW() - interval '12 days', NOW() - interval '10 days'),
        ('91000000-0000-4000-8000-000000000007', v_company_vng, v_candidate2, v_job_id, 'Hồ sơ ấn tượng, muốn biết thêm chi tiết', 'PENDING', NULL, NULL, NOW() - interval '4 hours', NOW() - interval '4 hours')
    ON CONFLICT (id) DO NOTHING;

    INSERT INTO contact_access_logs (id, company_id, hr_id, user_id, via, created_at)
    VALUES
        ('92000000-0000-4000-8000-000000000001', v_company_rikkeisoft, v_hr1, v_candidate1, 'APPROVED_REQUEST', NOW() - interval '5 days'),
        ('92000000-0000-4000-8000-000000000002', v_company_rikkeisoft, v_hr1, v_candidate1, 'APPROVED_REQUEST', NOW() - interval '4 days'),
        ('92000000-0000-4000-8000-000000000003', v_company_rikkeisoft, v_hr1, v_candidate1, 'APPROVED_REQUEST', NOW() - interval '3 days'),
        ('92000000-0000-4000-8000-000000000004', v_company_digital, v_hr3, v_candidate3, 'APPROVED_REQUEST', NOW() - interval '2 days'),
        ('92000000-0000-4000-8000-000000000005', v_company_digital, v_hr3, v_candidate4, 'APPROVED_REQUEST', NOW() - interval '1 day'),
        ('92000000-0000-4000-8000-000000000006', v_company_viettel, v_hr2, v_candidate1, 'APPROVED_REQUEST', NOW() - interval '9 days'),
        ('92000000-0000-4000-8000-000000000007', v_company_fpt, v_hr1, v_candidate5, 'APPLICATION', NOW() - interval '6 hours'),
        ('92000000-0000-4000-8000-000000000008', v_company_rikkeisoft, v_hr1, v_candidate2, 'APPLICATION', NOW() - interval '1 day'),
        ('92000000-0000-4000-8000-000000000009', v_company_vng, v_hr2, v_candidate2, 'APPLICATION', NOW() - interval '3 hours'),
        ('92000000-0000-4000-8000-000000000010', v_company_rikkeisoft, v_hr1, v_candidate3, 'APPLICATION', NOW() - interval '12 hours')
    ON CONFLICT (id) DO NOTHING;
END $$;
