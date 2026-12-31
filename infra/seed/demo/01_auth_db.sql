-- =============================================================================
-- DEMO SEED 01: auth_db (21 users + 25 login_histories + 4 used_sso_tickets + 2 password_reset_tokens)
-- Data-only (KHÔNG chứa DDL). Yêu cầu truyền -v ducanh_password_hash='<bcrypt_live_from_vps>'
-- Mật khẩu chung các tài khoản mẫu khác: Test@123
-- =============================================================================

\if :{?ducanh_password_hash}
\else
  \echo 'ERROR: Thiếu biến ducanh_password_hash (lấy live từ VPS trước khi reset).'
  \quit 1
\endif

SELECT CASE
    WHEN length(trim(:'ducanh_password_hash')) >= 20
         AND (
             left(:'ducanh_password_hash', 4) IN ('$2a$', '$2b$', '$2y$')
             OR left(:'ducanh_password_hash', 12) IN ('{bcrypt}$2a$', '{bcrypt}$2b$', '{bcrypt}$2y$')
             OR left(:'ducanh_password_hash', 15) = '{argon2}$argon2'
         )
    THEN 'OK'
    ELSE (SELECT (1/0)::text)
END AS _hash_guard \gset

INSERT INTO users (
    id, email, full_name, role, password_hash, company_id, lms_user_id,
    status, must_change_password, failed_login_count, locked_until, locked_reason, locked_at,
    created_at, updated_at
) VALUES
    -- ADMIN (1)
    ('7f07e166-c18f-41c0-9e4c-083c62812272', 'admin1@rikkeijobs.test', 'Quản trị viên Hệ thống', 'ADMIN', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    -- STAFF (2)
    ('febb9201-6c38-4ee4-a293-4144ef2c6142', 'staff1@rikkeijobs.test', 'Hoàng Thu Hà', 'STAFF', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    ('11543763-075b-4fac-a197-c106523d1b1a', 'staff2@rikkeijobs.test', 'Trần Quang Huy', 'STAFF', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    -- MENTOR (2)
    ('6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'Phạm Minh Đức', 'MENTOR', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    ('3670bafc-9fef-40b2-a8b2-9cbab0804253', 'mentor2@rikkeijobs.test', 'Vũ Hoàng Nam', 'MENTOR', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    -- HR (6: ducanhn2810 giữ nguyên password_hash live từ VPS)
    ('f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'hr1@rikkeijobs.test', 'HR Account One', 'HR', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', '11111111-1111-4111-8111-111111111111', NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    ('5326dd94-3eef-481a-ab1c-1067d9697875', 'ducanhn2810@gmail.com', 'Lê Tuyển Dụng', 'HR', :'ducanh_password_hash', '11111111-1111-4111-8111-111111111111', NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    ('3a69019f-9dbf-468e-be8c-d59b845ca555', 'hr2@rikkeijobs.test', 'HR Account Two', 'HR', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', '22222222-2222-4222-8222-222222222222', NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    ('1f176cc2-057b-4cc0-ab0e-f35a31fd3bee', 'hr3@rikkeijobs.test', 'HR Account Three', 'HR', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', '33333333-3333-4333-8333-333333333333', NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    ('43bfec68-1546-4b8d-a501-c18fe69a01e5', 'hr4@rikkeijobs.test', 'HR Account Four', 'HR', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', '44444444-4444-4444-8444-444444444444', NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    ('f015c129-aa6a-44f5-a2b3-d40e8bf0645f', 'hr5@rikkeijobs.test', 'HR Account Five', 'HR', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', '55555555-5555-4555-8555-555555555555', NULL, 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07', NOW()),
    -- CANDIDATE (10: std-001..std-010)
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'candidate1@rikkeijobs.test', 'Nguyễn Văn An', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-001', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-09-10 08:00:00+07', NOW()),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'candidate2@rikkeijobs.test', 'Trần Thị Bình', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-002', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-09-10 08:00:00+07', NOW()),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'candidate3@rikkeijobs.test', 'Lê Hoàng Cường', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-003', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-09-10 08:00:00+07', NOW()),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'candidate4@rikkeijobs.test', 'Phạm Thu Dung', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-004', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-09-10 08:00:00+07', NOW()),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'candidate5@rikkeijobs.test', 'Vũ Đức Giang', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-005', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-09-10 08:00:00+07', NOW()),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'candidate6@rikkeijobs.test', 'Đỗ Thị Hương', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-006', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-10-01 08:00:00+07', NOW()),
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'candidate7@rikkeijobs.test', 'Hoàng Văn Hải', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-007', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-10-01 08:00:00+07', NOW()),
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 'candidate8@rikkeijobs.test', 'Bùi Thị Khánh', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-008', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-10-01 08:00:00+07', NOW()),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'candidate9@rikkeijobs.test', 'Đặng Quốc Khánh', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-009', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-10-01 08:00:00+07', NOW()),
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 'candidate10@rikkeijobs.test', 'Ngô Mai Linh', 'CANDIDATE', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', NULL, 'std-010', 'ACTIVE', FALSE, 0, NULL, NULL, NULL, TIMESTAMPTZ '2026-10-01 08:00:00+07', NOW())
ON CONFLICT (email) DO UPDATE SET
    id = EXCLUDED.id,
    full_name = EXCLUDED.full_name,
    role = EXCLUDED.role,
    password_hash = EXCLUDED.password_hash,
    company_id = EXCLUDED.company_id,
    lms_user_id = EXCLUDED.lms_user_id,
    status = EXCLUDED.status,
    must_change_password = FALSE,
    failed_login_count = 0,
    locked_until = NULL,
    locked_reason = NULL,
    locked_at = NULL,
    updated_at = NOW();

-- 25 login_histories (20 SUCCESS + 5 FAILED, rải đều 2026-12-20..2026-12-30)
INSERT INTO login_histories (id, user_id, email, ip_address, user_agent, status, failure_reason, created_at) VALUES
    ('a1000001-0000-4000-8000-000000000001', '7f07e166-c18f-41c0-9e4c-083c62812272', 'admin1@rikkeijobs.test', '14.162.180.25', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-20 08:15:00+07'),
    ('a1000001-0000-4000-8000-000000000002', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'staff1@rikkeijobs.test', '118.70.124.90', 'Chrome/131 macOS', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-20 09:05:00+07'),
    ('a1000001-0000-4000-8000-000000000003', '11543763-075b-4fac-a197-c106523d1b1a', 'staff2@rikkeijobs.test', '118.70.124.91', 'Edge/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-21 08:30:00+07'),
    ('a1000001-0000-4000-8000-000000000004', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', '27.72.60.14', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-21 10:12:00+07'),
    ('a1000001-0000-4000-8000-000000000005', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'mentor2@rikkeijobs.test', '27.72.60.18', 'Safari/18 macOS', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-22 09:45:00+07'),
    ('a1000001-0000-4000-8000-000000000006', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'hr1@rikkeijobs.test', '113.190.44.10', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-22 14:20:00+07'),
    ('a1000001-0000-4000-8000-000000000007', '5326dd94-3eef-481a-ab1c-1067d9697875', 'ducanhn2810@gmail.com', '113.190.44.12', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-23 08:40:00+07'),
    ('a1000001-0000-4000-8000-000000000008', '3a69019f-9dbf-468e-be8c-d59b845ca555', 'hr2@rikkeijobs.test', '14.231.90.5', 'Firefox/133 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-23 11:05:00+07'),
    ('a1000001-0000-4000-8000-000000000009', '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee', 'hr3@rikkeijobs.test', '14.231.90.9', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-24 09:00:00+07'),
    ('a1000001-0000-4000-8000-000000000010', '43bfec68-1546-4b8d-a501-c18fe69a01e5', 'hr4@rikkeijobs.test', '115.79.14.2', 'Edge/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-24 15:10:00+07'),
    ('a1000001-0000-4000-8000-000000000011', 'f015c129-aa6a-44f5-a2b3-d40e8bf0645f', 'hr5@rikkeijobs.test', '171.244.12.7', 'Chrome/131 macOS', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-25 10:00:00+07'),
    ('a1000001-0000-4000-8000-000000000012', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'candidate1@rikkeijobs.test', '14.162.180.101', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-26 08:25:00+07'),
    ('a1000001-0000-4000-8000-000000000013', '797c5663-386b-4e96-9112-6d3e414b4449', 'candidate2@rikkeijobs.test', '14.162.180.102', 'Safari/18 iPhone', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-26 14:40:00+07'),
    ('a1000001-0000-4000-8000-000000000014', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'candidate3@rikkeijobs.test', '14.162.180.103', 'Chrome/131 macOS', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-27 09:15:00+07'),
    ('a1000001-0000-4000-8000-000000000015', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'candidate4@rikkeijobs.test', '14.162.180.104', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-27 16:05:00+07'),
    ('a1000001-0000-4000-8000-000000000016', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'candidate5@rikkeijobs.test', '14.162.180.105', 'Edge/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-28 08:50:00+07'),
    ('a1000001-0000-4000-8000-000000000017', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'candidate6@rikkeijobs.test', '14.162.180.106', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-28 13:20:00+07'),
    ('a1000001-0000-4000-8000-000000000018', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'candidate7@rikkeijobs.test', '14.162.180.107', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-29 10:10:00+07'),
    ('a1000001-0000-4000-8000-000000000019', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'candidate9@rikkeijobs.test', '14.162.180.109', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-29 17:30:00+07'),
    ('a1000001-0000-4000-8000-000000000020', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'candidate1@rikkeijobs.test', '14.162.180.101', 'Chrome/131 Windows', 'SUCCESS', NULL, TIMESTAMPTZ '2026-12-30 20:00:00+07'),
    ('a1000001-0000-4000-8000-000000000021', '3a69019f-9dbf-468e-be8c-d59b845ca555', 'hr2@rikkeijobs.test', '103.56.158.12', 'Chrome/131 Windows', 'FAILED', 'Sai mật khẩu', TIMESTAMPTZ '2026-12-23 11:02:00+07'),
    ('a1000001-0000-4000-8000-000000000022', '43bfec68-1546-4b8d-a501-c18fe69a01e5', 'hr4@rikkeijobs.test', '115.79.14.2', 'Edge/131 Windows', 'FAILED', 'Sai mật khẩu', TIMESTAMPTZ '2026-12-24 15:08:00+07'),
    ('a1000001-0000-4000-8000-000000000023', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'candidate8@rikkeijobs.test', '14.162.180.108', 'Chrome/131 Windows', 'FAILED', 'Sai mật khẩu', TIMESTAMPTZ '2026-12-27 21:00:00+07'),
    ('a1000001-0000-4000-8000-000000000024', NULL, 'unknown.demo@rikkeijobs.test', '45.117.82.22', 'curl/8.5.0', 'FAILED', 'Tài khoản không tồn tại', TIMESTAMPTZ '2026-12-29 03:15:00+07'),
    ('a1000001-0000-4000-8000-000000000025', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'candidate10@rikkeijobs.test', '14.162.180.110', 'Safari/18 macOS', 'FAILED', 'Vé SSO đã hết hạn', TIMESTAMPTZ '2026-12-30 09:40:00+07')
ON CONFLICT (id) DO NOTHING;

-- 4 used_sso_tickets (std-001..std-004)
INSERT INTO used_sso_tickets (ticket, used_at) VALUES
    ('sso-demo-used-std-001-20261228', TIMESTAMPTZ '2026-12-28 08:25:00+07'),
    ('sso-demo-used-std-002-20261228', TIMESTAMPTZ '2026-12-28 14:40:00+07'),
    ('sso-demo-used-std-003-20261229', TIMESTAMPTZ '2026-12-29 09:15:00+07'),
    ('sso-demo-used-std-004-20261230', TIMESTAMPTZ '2026-12-30 16:05:00+07')
ON CONFLICT (ticket) DO NOTHING;

-- 2 password_reset_tokens (1 đã dùng, 1 đã hết hạn; không có token đang hiệu lực cho ducanhn2810@gmail.com)
INSERT INTO password_reset_tokens (user_id, token_hash, expires_at, used_at, created_at) VALUES
    ('f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'aabbccdd11223344556677889900aabbccdd11223344556677889900demo0001', TIMESTAMPTZ '2026-12-15 10:30:00+07', TIMESTAMPTZ '2026-12-15 10:12:00+07', TIMESTAMPTZ '2026-12-15 10:00:00+07'),
    ('3a69019f-9dbf-468e-be8c-d59b845ca555', 'aabbccdd11223344556677889900aabbccdd11223344556677889900demo0002', TIMESTAMPTZ '2026-12-20 15:30:00+07', NULL, TIMESTAMPTZ '2026-12-20 15:00:00+07')
ON CONFLICT (token_hash) DO NOTHING;
