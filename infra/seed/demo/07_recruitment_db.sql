-- =============================================================================
-- DEMO SEED 07: recruitment_db (Demo 04/01/2027)
-- - 3 internship_batches (B1 CLOSED, B2 IN_PROGRESS, 2027-B1 OPEN)
-- - 6 internship_placements (status: PLACED | COMPLETED | CANCELLED)
-- - 10 recruitments (status SMALLINT: 0=SUBMITTED,1=SCREENING,2=INTERVIEW,3=OFFER,4=HIRED,5=REJECTED,6=WITHDRAWN)
-- - recruitment_status_history, 6 interview_rounds, 6 interview_slots,
--   2 interview_schedules (PRE-MARKED reminded_24h_at & reminded_1h_at = NOW() chống spam SMTP .test!)
-- - 3 offers (SENT | ACCEPTED | DECLINED), 1 employment_records, 2 evaluation_links, 2 partner_accounts
-- Yêu cầu truyền -v ducanh_password_hash='<bcrypt_live_from_vps>'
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

-- 1. Cập nhật 3 internship_batches
INSERT INTO internship_batches (batch_code, name, start_date, end_date, status, description, created_by, created_at, updated_at) VALUES
    ('IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', DATE '2026-09-15', DATE '2026-12-07', 'CLOSED', 'Đợt thực tập IOC học kỳ Mùa Thu 2026 (đã nghiệm thu và đóng đợt).', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-01 08:00:00+07', NOW()),
    ('IOC-2026-B2', 'Đợt thực tập IOC Mùa Đông 2026', DATE '2026-12-15', DATE '2027-03-08', 'IN_PROGRESS', 'Đợt thực tập IOC đang diễn ra (học kỳ Mùa Đông 2026).', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-01 08:00:00+07', NOW()),
    ('IOC-2027-B1', 'Đợt thực tập IOC Mùa Xuân 2027', DATE '2027-01-15', DATE '2027-04-15', 'OPEN', 'Đợt thực tập IOC mở đăng ký cho học kỳ Mùa Xuân 2027.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-20 08:00:00+07', NOW())
ON CONFLICT (batch_code) DO UPDATE SET
    name = EXCLUDED.name, start_date = EXCLUDED.start_date, end_date = EXCLUDED.end_date,
    status = EXCLUDED.status, description = EXCLUDED.description, updated_at = NOW();

-- 2. partner_accounts (chỉ nạp nếu bảng V1 tồn tại; DB baseline V2 không dùng bảng này)
SELECT (to_regclass('public.partner_accounts') IS NOT NULL) AS has_partner_accounts \gset
\if :has_partner_accounts
INSERT INTO partner_accounts (id, company_id, email, password_hash, full_name, must_change_password, failed_attempts, locked_until, created_at) VALUES
    ('f4c530f6-3b46-4e5d-b4db-ce699cd3db25', '11111111-1111-4111-8111-111111111111', 'hr1@rikkeijobs.test', '$2a$10$2Z6VwJiatiE4glJqyBe6B.zPas8w3WaPMKtfRns2.hGcmF/3U8.5S', 'HR Account One', FALSE, 0, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07'),
    ('5326dd94-3eef-481a-ab1c-1067d9697875', '11111111-1111-4111-8111-111111111111', 'ducanhn2810@gmail.com', :'ducanh_password_hash', 'Lê Tuyển Dụng', FALSE, 0, NULL, TIMESTAMPTZ '2026-11-01 08:00:00+07')
ON CONFLICT (email) DO UPDATE SET
    id = EXCLUDED.id, company_id = EXCLUDED.company_id, password_hash = EXCLUDED.password_hash,
    full_name = EXCLUDED.full_name, must_change_password = FALSE, failed_attempts = 0, locked_until = NULL;
\endif

-- 3. 10 recruitments (đủ 10/10 file PDF snapshot thật trong recruitment-uploads/<id>.pdf)
INSERT INTO recruitments (
    id, job_id, company_id, user_id, cv_id, cv_snapshot_url, cover_letter,
    candidate_email, status, interview_expired_count, source, ioc_batch_id, version, created_at, updated_at
) VALUES
    -- r-01: candidate1 -> j-pub-01 (INTERVIEW chờ chọn 3 slot OPEN 05-06/01/2027)
    ('77010000-0000-4000-8000-000000000001', 'd0000000-0000-4000-8000-000000000001', '11111111-1111-4111-8111-111111111111', 'ed854c07-f3eb-48f1-a186-4e7135f54645', '11000001-0000-4000-8000-000000000001', '/recruitments/77010000-0000-4000-8000-000000000001/cv-snapshot', 'Em rất mong được đóng góp kinh nghiệm Spring Boot và kết quả IOC-2026-B1 vào team Backend Rikkeisoft.', 'candidate1@rikkeijobs.test', 2, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-21 09:00:00', TIMESTAMP '2026-12-29 10:00:00'),
    -- r-02: candidate2 -> j-pub-02 (INTERVIEW đã chốt WebRTC live 04/01/2027 10:00 & 15:00)
    ('77010000-0000-4000-8000-000000000002', 'd0000000-0000-4000-8000-000000000002', '11111111-1111-4111-8111-111111111111', '797c5663-386b-4e96-9112-6d3e414b4449', '11000001-0000-4000-8000-000000000002', '/recruitments/77010000-0000-4000-8000-000000000002/cv-snapshot', 'Ứng tuyển vị trí React Frontend Developer với thế mạnh TypeScript và tối ưu UI.', 'candidate2@rikkeijobs.test', 2, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-22 09:00:00', TIMESTAMP '2026-12-30 10:00:00'),
    -- r-03: candidate3 -> j-pub-01 (OFFER SENT hạn 15/01/2027)
    ('77010000-0000-4000-8000-000000000003', 'd0000000-0000-4000-8000-000000000001', '11111111-1111-4111-8111-111111111111', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', '11000001-0000-4000-8000-000000000003', '/recruitments/77010000-0000-4000-8000-000000000003/cv-snapshot', 'Ứng tuyển Backend Java từ thủ khoa nhóm Rikkei Jobs MVP IOC-2026-B1.', 'candidate3@rikkeijobs.test', 3, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-12 09:00:00', TIMESTAMP '2026-12-29 14:00:00'),
    -- r-04: candidate5 -> j-pub-02 (HIRED + employment_records)
    ('77010000-0000-4000-8000-000000000004', 'd0000000-0000-4000-8000-000000000002', '11111111-1111-4111-8111-111111111111', '6257a31f-e618-4ec1-ad25-67574b41a04e', '11000001-0000-4000-8000-000000000005', '/recruitments/77010000-0000-4000-8000-000000000004/cv-snapshot', 'Ứng tuyển React Frontend Developer sau đợt thực tập Dashboard.', 'candidate5@rikkeijobs.test', 4, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-09 09:00:00', TIMESTAMP '2026-12-26 16:00:00'),
    -- r-05: candidate9 -> j-pub-03 (owner: ducanhn2810 — SCREENING)
    ('77010000-0000-4000-8000-000000000005', 'd0000000-0000-4000-8000-000000000003', '11111111-1111-4111-8111-111111111111', '6f7d791c-8ef0-4404-ab53-5871eb562621', '11000001-0000-4000-8000-000000000009', '/recruitments/77010000-0000-4000-8000-000000000005/cv-snapshot', 'Ứng tuyển vị trí Fullstack Engineer (Java + React) do chị Lê Tuyển Dụng phụ trách.', 'candidate9@rikkeijobs.test', 1, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-24 09:00:00', TIMESTAMP '2026-12-27 11:00:00'),
    -- r-06: candidate4 -> j-pub-04 (SUBMITTED)
    ('77010000-0000-4000-8000-000000000006', 'd0000000-0000-4000-8000-000000000004', '22222222-2222-4222-8222-222222222222', 'f848319f-9e6e-4815-a697-2fe2400fd32f', '11000001-0000-4000-8000-000000000004', '/recruitments/77010000-0000-4000-8000-000000000006/cv-snapshot', 'Em đang hoàn thiện khóa Docker trên LMS và mong muốn thử sức vị trí Junior DevOps.', 'candidate4@rikkeijobs.test', 0, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-29 15:00:00', TIMESTAMP '2026-12-29 15:00:00'),
    -- r-07: candidate6 -> j-pub-05 (SCREENING)
    ('77010000-0000-4000-8000-000000000007', 'd0000000-0000-4000-8000-000000000005', '33333333-3333-4333-8333-333333333333', 'c633fa6f-51e7-4257-a13b-9bc051acab55', '11000001-0000-4000-8000-000000000006', '/recruitments/77010000-0000-4000-8000-000000000007/cv-snapshot', 'Quan tâm vị trí QA Automation Engineer tại FPT Software.', 'candidate6@rikkeijobs.test', 1, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-23 10:00:00', TIMESTAMP '2026-12-25 14:00:00'),
    -- r-08: candidate8 -> j-pub-06 (REJECTED)
    ('77010000-0000-4000-8000-000000000008', 'd0000000-0000-4000-8000-000000000006', '22222222-2222-4222-8222-222222222222', '7d26abe3-98c9-4af8-a904-e57f81783d54', '11000001-0000-4000-8000-000000000008', '/recruitments/77010000-0000-4000-8000-000000000008/cv-snapshot', 'Ứng tuyển Data Engineer Fresher.', 'candidate8@rikkeijobs.test', 5, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-10 09:00:00', TIMESTAMP '2026-12-18 17:00:00'),
    -- r-09: candidate8 -> j-pub-07 (WITHDRAWN)
    ('77010000-0000-4000-8000-000000000009', 'd0000000-0000-4000-8000-000000000007', '44444444-4444-4444-8444-444444444444', '7d26abe3-98c9-4af8-a904-e57f81783d54', '11000001-0000-4000-8000-000000000008', '/recruitments/77010000-0000-4000-8000-000000000009/cv-snapshot', 'Ứng tuyển Mobile React Native Developer (đã chủ động rút đơn).', 'candidate8@rikkeijobs.test', 6, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-14 09:00:00', TIMESTAMP '2026-12-17 11:00:00'),
    -- r-10: candidate3 -> j-pub-08 (OFFER DECLINED)
    ('77010000-0000-4000-8000-000000000010', 'd0000000-0000-4000-8000-000000000008', '55555555-5555-4555-8555-555555555555', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', '11000001-0000-4000-8000-000000000003', '/recruitments/77010000-0000-4000-8000-000000000010/cv-snapshot', 'Ứng tuyển Java Backend Developer Middle tại VNG Cloud.', 'candidate3@rikkeijobs.test', 3, 0, 'DIRECT_APPLY', NULL, 0, TIMESTAMP '2026-12-10 10:00:00', TIMESTAMP '2026-12-22 15:00:00')
ON CONFLICT (id) DO NOTHING;

-- 4. recruitment_status_history (22 dòng chuyển trạng thái)
INSERT INTO recruitment_status_history (id, recruitment_id, from_status, to_status, actor_id, note, created_at) VALUES
    ('77020000-0000-4000-8000-000000000001', '77010000-0000-4000-8000-000000000001', 0, 1, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Hồ sơ đạt điểm khớp 92.5%, chuyển sàng lọc.', TIMESTAMP '2026-12-23 09:00:00'),
    ('77020000-0000-4000-8000-000000000002', '77010000-0000-4000-8000-000000000001', 1, 2, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Mời phỏng vấn kỹ thuật Java & Spring Boot (gửi 3 khung giờ).', TIMESTAMP '2026-12-29 10:00:00'),
    ('77020000-0000-4000-8000-000000000003', '77010000-0000-4000-8000-000000000002', 0, 1, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Chuyển vòng sàng lọc Frontend.', TIMESTAMP '2026-12-24 09:00:00'),
    ('77020000-0000-4000-8000-000000000004', '77010000-0000-4000-8000-000000000002', 1, 2, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Đã chốt lịch phỏng vấn WebRTC ngày 04/01/2027.', TIMESTAMP '2026-12-30 10:00:00'),
    ('77020000-0000-4000-8000-000000000005', '77010000-0000-4000-8000-000000000003', 0, 1, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Hồ sơ nổi bật.', TIMESTAMP '2026-12-14 09:00:00'),
    ('77020000-0000-4000-8000-000000000006', '77010000-0000-4000-8000-000000000003', 1, 2, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Mời phỏng vấn.', TIMESTAMP '2026-12-16 09:00:00'),
    ('77020000-0000-4000-8000-000000000007', '77010000-0000-4000-8000-000000000003', 2, 3, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Phỏng vấn đạt 88/100, gửi Offer chính thức.', TIMESTAMP '2026-12-29 14:00:00'),
    ('77020000-0000-4000-8000-000000000008', '77010000-0000-4000-8000-000000000004', 0, 1, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Hồ sơ đạt chuẩn.', TIMESTAMP '2026-12-11 09:00:00'),
    ('77020000-0000-4000-8000-000000000009', '77010000-0000-4000-8000-000000000004', 1, 2, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Mời phỏng vấn.', TIMESTAMP '2026-12-13 09:00:00'),
    ('77020000-0000-4000-8000-000000000010', '77010000-0000-4000-8000-000000000004', 2, 3, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'Gửi Offer sau phỏng vấn đạt 91/100.', TIMESTAMP '2026-12-22 14:00:00'),
    ('77020000-0000-4000-8000-000000000011', '77010000-0000-4000-8000-000000000004', 3, 4, '6257a31f-e618-4ec1-ad25-67574b41a04e', 'Ứng viên chấp nhận Offer nhận việc.', TIMESTAMP '2026-12-26 16:00:00'),
    ('77020000-0000-4000-8000-000000000012', '77010000-0000-4000-8000-000000000005', 0, 1, '5326dd94-3eef-481a-ab1c-1067d9697875', 'HR Lê Tuyển Dụng tiếp nhận sàng lọc.', TIMESTAMP '2026-12-27 11:00:00'),
    ('77020000-0000-4000-8000-000000000013', '77010000-0000-4000-8000-000000000007', 0, 1, '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee', 'Chuyển vòng sàng lọc hồ sơ QA.', TIMESTAMP '2026-12-25 14:00:00'),
    ('77020000-0000-4000-8000-000000000014', '77010000-0000-4000-8000-000000000008', 0, 1, '3a69019f-9dbf-468e-be8c-d59b845ca555', 'Xem xét hồ sơ Data Engineer.', TIMESTAMP '2026-12-12 09:00:00'),
    ('77020000-0000-4000-8000-000000000015', '77010000-0000-4000-8000-000000000008', 1, 2, '3a69019f-9dbf-468e-be8c-d59b845ca555', 'Phỏng vấn chuyên môn SQL & Python.', TIMESTAMP '2026-12-15 09:00:00'),
    ('77020000-0000-4000-8000-000000000016', '77010000-0000-4000-8000-000000000008', 2, 5, '3a69019f-9dbf-468e-be8c-d59b845ca555', 'Không đạt vòng 1: thiếu kinh nghiệm Python ETL & tối ưu SQL.', TIMESTAMP '2026-12-18 17:00:00'),
    ('77020000-0000-4000-8000-000000000017', '77010000-0000-4000-8000-000000000009', 0, 6, '7d26abe3-98c9-4af8-a904-e57f81783d54', 'Ứng viên chủ động rút đơn do đổi định hướng nghề nghiệp.', TIMESTAMP '2026-12-17 11:00:00'),
    ('77020000-0000-4000-8000-000000000018', '77010000-0000-4000-8000-000000000010', 0, 2, 'f015c129-aa6a-44f5-a2b3-d40e8bf0645f', 'Mời phỏng vấn nhanh.', TIMESTAMP '2026-12-13 10:00:00'),
    ('77020000-0000-4000-8000-000000000019', '77010000-0000-4000-8000-000000000010', 2, 3, 'f015c129-aa6a-44f5-a2b3-d40e8bf0645f', 'Gửi Offer Java Mid (ứng viên đã từ chối ngày 22/12).', TIMESTAMP '2026-12-19 10:00:00')
ON CONFLICT (id) DO NOTHING;

-- 5. 6 interview_rounds (không ghi updated_at vì InterviewRound entity không khai báo cột này)
INSERT INTO interview_rounds (
    id, recruitment_id, round_no, name, interviewer_email, scheduled_at, result, score, note,
    slots_response_deadline, pending_invitation, invited_by_user_id, score_edit_count, created_at
) VALUES
    ('77030000-0000-4000-8000-000000000001', '77010000-0000-4000-8000-000000000001', 1, 'Phỏng vấn Kỹ thuật Java & Spring Boot', 'mentor1@rikkeijobs.test', NULL, 'PENDING', NULL, 'Đang chờ ứng viên chọn 1 trong 3 khung giờ (05–06/01/2027).', TIMESTAMPTZ '2027-01-06 18:00:00+07', TRUE, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 0, TIMESTAMP '2026-12-29 10:00:00'),
    ('77030000-0000-4000-8000-000000000002', '77010000-0000-4000-8000-000000000002', 1, 'Phỏng vấn Live React (Buổi sáng Demo 04/01)', 'mentor1@rikkeijobs.test', TIMESTAMP '2027-01-04 10:00:00', 'PENDING', NULL, 'Lịch chính phục vụ demo phòng WebRTC trực tiếp ngày 04/01/2027.', NULL, FALSE, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 0, TIMESTAMP '2026-12-30 10:00:00'),
    ('77030000-0000-4000-8000-000000000003', '77010000-0000-4000-8000-000000000002', 2, 'Phỏng vấn Live React (Dự phòng buổi chiều 04/01)', 'mentor1@rikkeijobs.test', TIMESTAMP '2027-01-04 15:00:00', 'PENDING', NULL, 'Phòng dự phòng WebRTC buổi chiều ngày 04/01/2027.', NULL, FALSE, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 0, TIMESTAMP '2026-12-30 10:05:00'),
    ('77030000-0000-4000-8000-000000000004', '77010000-0000-4000-8000-000000000003', 1, 'Phỏng vấn Kỹ thuật Fullstack', 'mentor1@rikkeijobs.test', TIMESTAMP '2026-12-22 14:00:00', 'PASS', 88, 'Kiến thức microservices rất vững, đề xuất Offer.', NULL, FALSE, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 0, TIMESTAMP '2026-12-16 09:00:00'),
    ('77030000-0000-4000-8000-000000000005', '77010000-0000-4000-8000-000000000004', 1, 'Phỏng vấn Frontend & Culture Fit', 'mentor2@rikkeijobs.test', TIMESTAMP '2026-12-18 10:00:00', 'PASS', 91, 'Xuất sắc, phù hợp văn hóa đội ngũ.', NULL, FALSE, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 0, TIMESTAMP '2026-12-13 09:00:00'),
    ('77030000-0000-4000-8000-000000000006', '77010000-0000-4000-8000-000000000008', 1, 'Phỏng vấn SQL & Python ETL', 'hr2@rikkeijobs.test', TIMESTAMP '2026-12-17 14:00:00', 'FAIL', 45, 'Chưa đáp ứng yêu cầu tối ưu truy vấn lớn và Python ETL.', NULL, FALSE, '3a69019f-9dbf-468e-be8c-d59b845ca555', 0, TIMESTAMP '2026-12-15 09:00:00'),
    ('77030000-0000-4000-8000-000000000007', '77010000-0000-4000-8000-000000000010', 1, 'Phỏng vấn Kỹ thuật Java Middle (Fast-track)', 'hr5@rikkeijobs.test', TIMESTAMP '2026-12-16 14:00:00', 'PASS', 86, 'Đạt kỹ thuật Java Core & Spring Boot ở mức Middle, đề xuất gửi Offer.', NULL, FALSE, 'f015c129-aa6a-44f5-a2b3-d40e8bf0645f', 0, TIMESTAMP '2026-12-13 10:00:00')
ON CONFLICT (id) DO NOTHING;

-- 6. 6 interview_slots (3 OPEN cho r-01, 2 PICKED cho r-02 ngày 04/01/2027, 1 EXPIRED lịch sử)
INSERT INTO interview_slots (id, round_id, start_at, end_at, status, created_at) VALUES
    ('77040000-0000-4000-8000-000000000001', '77030000-0000-4000-8000-000000000001', TIMESTAMPTZ '2027-01-05 09:00:00+07', TIMESTAMPTZ '2027-01-05 10:00:00+07', 'OPEN', NOW()),
    ('77040000-0000-4000-8000-000000000002', '77030000-0000-4000-8000-000000000001', TIMESTAMPTZ '2027-01-05 14:00:00+07', TIMESTAMPTZ '2027-01-05 15:00:00+07', 'OPEN', NOW()),
    ('77040000-0000-4000-8000-000000000003', '77030000-0000-4000-8000-000000000001', TIMESTAMPTZ '2027-01-06 16:00:00+07', TIMESTAMPTZ '2027-01-06 17:00:00+07', 'OPEN', NOW()),
    ('77040000-0000-4000-8000-000000000004', '77030000-0000-4000-8000-000000000002', TIMESTAMPTZ '2027-01-04 10:00:00+07', TIMESTAMPTZ '2027-01-04 11:00:00+07', 'PICKED', NOW()),
    ('77040000-0000-4000-8000-000000000005', '77030000-0000-4000-8000-000000000003', TIMESTAMPTZ '2027-01-04 15:00:00+07', TIMESTAMPTZ '2027-01-04 16:00:00+07', 'PICKED', NOW()),
    ('77040000-0000-4000-8000-000000000006', '77030000-0000-4000-8000-000000000006', TIMESTAMPTZ '2026-12-16 09:00:00+07', TIMESTAMPTZ '2026-12-16 10:00:00+07', 'EXPIRED', TIMESTAMPTZ '2026-12-15 09:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 7. 2 interview_schedules (PRE-MARK reminded_24h_at & reminded_1h_at = NOW() chống SMTP spam tới .test!)
INSERT INTO interview_schedules (
    id, round_id, slot_id, meet_url, reminded_24h_at, reminded_1h_at, status,
    recording_status, recording_active, confirmation_status, confirmed_at, version, created_at, updated_at
) VALUES
    ('77050000-0000-4000-8000-000000000001', '77030000-0000-4000-8000-000000000002', '77040000-0000-4000-8000-000000000004',
     '/interviews/room/77050000-0000-4000-8000-000000000001', NOW(), NOW(), 'SCHEDULED',
     'NONE', FALSE, 'CONFIRMED', NOW(), 0, TIMESTAMPTZ '2026-12-30 10:00:00+07', NOW()),
    ('77050000-0000-4000-8000-000000000002', '77030000-0000-4000-8000-000000000003', '77040000-0000-4000-8000-000000000005',
     '/interviews/room/77050000-0000-4000-8000-000000000002', NOW(), NOW(), 'SCHEDULED',
     'NONE', FALSE, 'CONFIRMED', NOW(), 0, TIMESTAMPTZ '2026-12-30 10:05:00+07', NOW())
ON CONFLICT (id) DO NOTHING;

-- 8. 3 offers (SENT | ACCEPTED | DECLINED)
INSERT INTO offers (
    id, application_id, company_name, position, salary, start_date, work_location, note,
    response_deadline, status, responded_at, decline_reason, version, created_at, updated_at
) VALUES
    ('77060000-0000-4000-8000-000000000001', '77010000-0000-4000-8000-000000000003', 'Công ty Cổ phần Rikkeisoft', 'Java Backend Developer (Fresher / Junior)', 18000000.00, DATE '2027-02-01', 'Tầng 21, Tòa nhà Handico, Hà Nội', 'Chúc mừng bạn vượt qua vòng phỏng vấn! Vui lòng phản hồi trước 15/01/2027.', TIMESTAMPTZ '2027-01-15 23:59:59+07', 'SENT', NULL, NULL, 0, TIMESTAMPTZ '2026-12-29 14:00:00+07', NOW()),
    ('77060000-0000-4000-8000-000000000002', '77010000-0000-4000-8000-000000000004', 'Công ty Cổ phần Rikkeisoft', 'React Frontend Developer', 19000000.00, DATE '2027-01-18', 'Tầng 12, Tòa nhà FHome, Đà Nẵng', 'Thư mời nhận việc chính thức sau IOC-2026-B1.', TIMESTAMPTZ '2026-12-30 23:59:59+07', 'ACCEPTED', TIMESTAMPTZ '2026-12-26 16:00:00+07', NULL, 0, TIMESTAMPTZ '2026-12-22 14:00:00+07', TIMESTAMPTZ '2026-12-26 16:00:00+07'),
    ('77060000-0000-4000-8000-000000000003', '77010000-0000-4000-8000-000000000010', 'VNG Cloud & Digital Hub', 'Java Backend Developer (Middle)', 28000000.00, DATE '2027-02-01', 'Quận 7, TP. Hồ Chí Minh', 'Thư mời làm việc tại TP. Hồ Chí Minh.', TIMESTAMPTZ '2026-12-28 23:59:59+07', 'DECLINED', TIMESTAMPTZ '2026-12-22 15:00:00+07', 'Em ưu tiên cơ hội làm việc gần gia đình tại Hà Nội.', 0, TIMESTAMPTZ '2026-12-19 10:00:00+07', TIMESTAMPTZ '2026-12-22 15:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 9. 1 employment_records (candidate5 HIRED)
INSERT INTO employment_records (id, user_id, company_id, company_name, job_id, application_id, position, start_date, confirmed_at, created_at) VALUES
    ('77070000-0000-4000-8000-000000000001', '6257a31f-e618-4ec1-ad25-67574b41a04e', '11111111-1111-4111-8111-111111111111', 'Công ty Cổ phần Rikkeisoft', 'd0000000-0000-4000-8000-000000000002', '77010000-0000-4000-8000-000000000004', 'React Frontend Developer', DATE '2027-01-18', TIMESTAMPTZ '2026-12-26 16:00:00+07', TIMESTAMPTZ '2026-12-26 16:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 10. 8 internship_placements (khớp 1-1 job_enrolled_candidates; status CHECK: PLACED | COMPLETED | CANCELLED)
INSERT INTO internship_placements (
    id, job_id, user_id, application_id, batch_id, status, placed_by, placed_at,
    cancelled_by, cancelled_at, source, mentor_id, mentor_email, completed_by, completed_at
) VALUES
    ('77080000-0000-4000-8000-000000000001', 'd0000000-0000-4000-8000-000000000091', 'ed854c07-f3eb-48f1-a186-4e7135f54645', '77090000-0000-4000-8000-000000000001', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, 'STAFF_PLACED', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-07 17:00:00+07'),
    ('77080000-0000-4000-8000-000000000002', 'd0000000-0000-4000-8000-000000000091', '797c5663-386b-4e96-9112-6d3e414b4449', '77090000-0000-4000-8000-000000000002', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, 'STAFF_PLACED', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-07 17:00:00+07'),
    ('77080000-0000-4000-8000-000000000003', 'd0000000-0000-4000-8000-000000000091', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', '77090000-0000-4000-8000-000000000003', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, 'STAFF_PLACED', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-07 17:00:00+07'),
    ('77080000-0000-4000-8000-000000000004', 'd0000000-0000-4000-8000-000000000091', 'f848319f-9e6e-4815-a697-2fe2400fd32f', '77090000-0000-4000-8000-000000000004', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, 'STAFF_PLACED', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-07 17:00:00+07'),
    ('77080000-0000-4000-8000-000000000005', 'd0000000-0000-4000-8000-000000000093', '6257a31f-e618-4ec1-ad25-67574b41a04e', '77090000-0000-4000-8000-000000000005', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, 'STAFF_PLACED', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'mentor2@rikkeijobs.test', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-07 17:00:00+07'),
    ('77080000-0000-4000-8000-000000000006', 'd0000000-0000-4000-8000-000000000092', 'c633fa6f-51e7-4257-a13b-9bc051acab55', '77090000-0000-4000-8000-000000000006', 'IOC-2026-B2', 'PLACED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-15 08:30:00+07', NULL, NULL, 'INTERNAL_IOC', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', NULL, NULL),
    ('77080000-0000-4000-8000-000000000007', 'd0000000-0000-4000-8000-000000000092', '797c5663-386b-4e96-9112-6d3e414b4449', '77090000-0000-4000-8000-000000000007', 'IOC-2026-B2', 'CANCELLED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-15 09:00:00+07', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-18 10:00:00+07', 'INTERNAL_IOC', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', NULL, NULL),
    ('77080000-0000-4000-8000-000000000008', 'd0000000-0000-4000-8000-000000000091', '1c1cae0c-2691-4876-a05e-e1c133a1f013', '77090000-0000-4000-8000-000000000008', 'IOC-2026-B1', 'CANCELLED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-11-28 16:00:00+07', 'STAFF_PLACED', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', NULL, NULL)
ON CONFLICT (id) DO NOTHING;

-- 11. 2 evaluation_links (1 còn hạn IOC-2026-B2, 1 đã dùng IOC-2026-B1)
INSERT INTO evaluation_links (id, token_hash, mentor_email, user_id, batch_id, evaluation_id, expires_at, used_at, created_at, lms_user_id)
SELECT v.id::uuid, v.thash, v.memail, v.uid::uuid, b.id, v.eid::uuid, v.exp, v.used, v.cat, v.lms_id
FROM (VALUES
    ('770a0000-0000-4000-8000-000000000001', 'eedd11223344556677889900aabbccddeedd11223344556677889900demo0001', 'mentor1@rikkeijobs.test', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'IOC-2026-B2', NULL, TIMESTAMPTZ '2027-02-15 23:59:59+07', NULL, TIMESTAMPTZ '2026-12-28 09:00:00+07', 'std-006'),
    ('770a0000-0000-4000-8000-000000000002', 'eedd11223344556677889900aabbccddeedd11223344556677889900demo0002', 'mentor1@rikkeijobs.test', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'IOC-2026-B1', '48000001-0000-4000-8000-000000000001', TIMESTAMPTZ '2026-12-20 23:59:59+07', TIMESTAMPTZ '2026-12-08 10:00:00+07', TIMESTAMPTZ '2026-12-01 09:00:00+07', 'std-001')
) AS v(id, thash, memail, uid, bcode, eid, exp, used, cat, lms_id)
JOIN internship_batches b ON b.batch_code = v.bcode
ON CONFLICT (token_hash) DO NOTHING;
