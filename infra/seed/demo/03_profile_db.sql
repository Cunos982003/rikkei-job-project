-- =============================================================================
-- DEMO SEED 03: profile_db (10 candidate_profiles, 12 educations, 8 certificates,
-- 11 cvs + cv_sections, 5+4 files, 6 internships + 14 tasks, 8 portfolio_projects,
-- 4 portfolio_media, 6 mentor_candidate_assignments, 10 profile_reviews, 4 profile_edits,
-- 2 sync_runs + 6 sync_run_sources, 30 external_records (synced_at=NOW()), 1 manual_override,
-- 3 contact_requests, 3 contact_access_logs). Data-only.
-- =============================================================================

INSERT INTO candidate_profiles (
    user_id, full_name, dob, gender, phone, email, address, avatar_url, headline, summary,
    program, class_code, course_name, visibility, consent_at, consent_withdrawn_at,
    created_at, updated_at, version
) VALUES
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'Nguyễn Văn An', DATE '2003-04-12', 'MALE', '0912345601', 'candidate1@rikkeijobs.test', 'Nam Từ Liêm, Hà Nội', NULL,
     'Java Backend Developer (Fresher / Junior)', 'Kỹ sư Java Backend nền tảng vững về Java Core, Spring Boot, PostgreSQL và Docker. Hoàn thành xuất sắc IOC-2026-B1 (85.5/100).',
     'Lập trình Java Fullstack Chuyên sâu', 'JV-2026-01', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PUBLIC', TIMESTAMPTZ '2026-11-10 09:00:00+07', NULL, TIMESTAMPTZ '2026-09-12 08:00:00+07', NOW(), 0),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'Trần Thị Bình', DATE '2003-07-21', 'FEMALE', '0912345602', 'candidate2@rikkeijobs.test', 'Hải Châu, Đà Nẵng', NULL,
     'React Frontend Developer', 'Lập trình viên Frontend chuyên React 19, TypeScript và Tailwind CSS. Đã hoàn thành IOC-2026-B1 nhóm E-Commerce UI.',
     'Phát triển Frontend ReactJS Chuyên nghiệp', 'FE-2026-01', 'Khóa đào tạo Kỹ sư Frontend React', 'PUBLIC', TIMESTAMPTZ '2026-11-12 09:00:00+07', NULL, TIMESTAMPTZ '2026-09-12 08:00:00+07', NOW(), 0),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Lê Hoàng Cường', DATE '2002-11-05', 'MALE', '0912345603', 'candidate3@rikkeijobs.test', 'Cầu Giấy, Hà Nội', NULL,
     'Fullstack Software Engineer (Java + React)', 'Thủ khoa nhóm MVP đợt thực tập IOC-2026-B1 (91.0/100), đã hoàn tất 100% lộ trình học bổ sung LMS.',
     'Kỹ sư Phần mềm Fullstack (Java + React)', 'FS-2026-01', 'Khóa đào tạo Fullstack Enterprise', 'PUBLIC', TIMESTAMPTZ '2026-11-13 09:00:00+07', NULL, TIMESTAMPTZ '2026-09-12 08:00:00+07', NOW(), 0),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'Phạm Thu Dung', DATE '2003-09-18', 'FEMALE', '0912345604', 'candidate4@rikkeijobs.test', 'Thanh Xuân, Hà Nội', NULL,
     'Java Backend Intern — Đang nâng cao Docker & Spring Boot', 'Ứng viên định hướng Backend Java, đang chủ động hoàn thành lộ trình học bù kỹ năng Docker, Spring Boot và SQL trên LMS.',
     'Lập trình Java Backend Nền tảng', 'JV-2026-01', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PUBLIC', TIMESTAMPTZ '2026-11-15 09:00:00+07', NULL, TIMESTAMPTZ '2026-09-12 08:00:00+07', NOW(), 0),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'Vũ Đức Giang', DATE '2003-01-30', 'MALE', '0912345605', 'candidate5@rikkeijobs.test', 'Hải Châu, Đà Nẵng', NULL,
     'Frontend Engineer (Đã nhận việc — HIRED)', 'Chuyên React, TypeScript, Recharts; đã nhận Offer chính thức tại Công ty Cổ phần Rikkeisoft sau IOC-2026-B1.',
     'Phát triển Frontend & Analytics Dashboard', 'FE-2026-01', 'Khóa đào tạo Kỹ sư Frontend React', 'PUBLIC', TIMESTAMPTZ '2026-11-16 09:00:00+07', NULL, TIMESTAMPTZ '2026-09-12 08:00:00+07', NOW(), 0),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'Đỗ Thị Hương', DATE '2004-02-14', 'FEMALE', '0912345606', 'candidate6@rikkeijobs.test', 'Cầu Giấy, Hà Nội', NULL,
     'Fullstack Intern — Đang thực tập IOC-2026-B2', 'Thực tập sinh năng động tại nhóm Fullstack IOC Mùa Đông 2026.',
     'Kỹ sư Phần mềm Fullstack (Java + React)', 'FE-2026-02', 'Khóa đào tạo Fullstack Enterprise', 'PUBLIC', TIMESTAMPTZ '2026-12-02 09:00:00+07', NULL, TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW(), 0),
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'Hoàng Văn Hải', DATE '2003-08-08', 'MALE', '0912345607', 'candidate7@rikkeijobs.test', 'Đống Đa, Hà Nội', NULL,
     'Java Backend Junior (Chờ duyệt hồ sơ)', 'Đã đồng ý công khai hồ sơ năng lực, đang chờ Cán bộ tuyển dụng phê duyệt.',
     'Lập trình Java Backend Nền tảng', 'JV-2026-02', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PENDING', TIMESTAMPTZ '2026-12-28 14:00:00+07', NULL, TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW(), 0),
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 'Bùi Thị Khánh', DATE '2003-10-25', 'FEMALE', '0912345608', 'candidate8@rikkeijobs.test', 'Quận 7, TP. Hồ Chí Minh', NULL,
     'QA Automation Tester (Hồ sơ riêng tư)', 'Hồ sơ để chế độ Riêng tư — dùng kiểm chứng phân quyền không lộ thông tin với HR.',
     'Kiểm thử Phần mềm QA Automation', 'QA-2026-01', 'Khóa đào tạo QA Automation Engineer', 'PRIVATE', NULL, NULL, TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW(), 0),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'Đặng Quốc Khánh', DATE '2003-03-17', 'MALE', '0912345609', 'candidate9@rikkeijobs.test', 'Hai Bà Trưng, Hà Nội', NULL,
     'Java Fullstack Developer', 'Ứng viên ứng tuyển vị trí Fullstack Engineer do HR Lê Tuyển Dụng phụ trách.',
     'Lập trình Java Fullstack Chuyên sâu', 'JV-2026-02', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PUBLIC', TIMESTAMPTZ '2026-12-08 09:00:00+07', NULL, TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW(), 0),
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 'Ngô Mai Linh', DATE '2004-06-03', 'FEMALE', '0912345610', 'candidate10@rikkeijobs.test', 'Ba Đình, Hà Nội', NULL,
     'Data Analytics Intern (Cần bổ sung hồ sơ)', 'Hồ sơ tạm bị trả lại để bổ sung minh chứng học vấn và cập nhật mô tả dự án.',
     'Phân tích Dữ liệu Data Analytics', 'DA-2026-01', 'Khóa đào tạo Data Analytics', 'REJECTED', TIMESTAMPTZ '2026-12-05 09:00:00+07', NULL, TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW(), 0)
ON CONFLICT (user_id) DO UPDATE SET
    full_name = EXCLUDED.full_name, headline = EXCLUDED.headline, summary = EXCLUDED.summary,
    program = EXCLUDED.program, class_code = EXCLUDED.class_code, course_name = EXCLUDED.course_name,
    visibility = EXCLUDED.visibility, consent_at = EXCLUDED.consent_at, updated_at = NOW();

-- 12 educations
INSERT INTO educations (id, user_id, school, major, from_date, to_date, gpa, note) VALUES
    ('12000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'Đại học Bách khoa Hà Nội', 'Công nghệ Thông tin', DATE '2022-09-01', DATE '2026-06-30', 3.55, 'Tốt nghiệp loại Giỏi'),
    ('12000001-0000-4000-8000-000000000002', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'Rikkei Academy', 'Java Fullstack Chuyên sâu (JV-2026-01)', DATE '2025-10-01', DATE '2026-09-01', 3.80, 'Học viên xuất sắc'),
    ('12000001-0000-4000-8000-000000000003', '797c5663-386b-4e96-9112-6d3e414b4449', 'Đại học Bách khoa Đà Nẵng', 'Kỹ thuật Phần mềm', DATE '2022-09-01', DATE '2026-06-30', 3.48, 'Câu lạc bộ Web UI'),
    ('12000001-0000-4000-8000-000000000004', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Đại học Công nghệ - ĐHQGHN', 'Khoa học Máy tính', DATE '2021-09-01', DATE '2025-06-30', 3.72, 'Thủ khoa nhóm dự án MVP'),
    ('12000001-0000-4000-8000-000000000005', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Rikkei Academy', 'Fullstack Enterprise (FS-2026-01)', DATE '2025-10-01', DATE '2026-09-01', 3.90, 'Top 1 toàn khóa'),
    ('12000001-0000-4000-8000-000000000006', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'Học viện Công nghệ Bưu chính Viễn thông', 'Hệ thống Thông tin', DATE '2022-09-01', DATE '2026-06-30', 3.15, NULL),
    ('12000001-0000-4000-8000-000000000007', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'Đại học Bách khoa Đà Nẵng', 'Công nghệ Thông tin', DATE '2022-09-01', DATE '2026-06-30', 3.52, NULL),
    ('12000001-0000-4000-8000-000000000008', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'Đại học FPT', 'Kỹ thuật Phần mềm', DATE '2023-09-01', DATE '2027-06-30', 3.38, 'Đang học năm cuối'),
    ('12000001-0000-4000-8000-000000000009', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'Đại học Thủy Lợi', 'Công nghệ Thông tin', DATE '2022-09-01', DATE '2026-06-30', 3.22, NULL),
    ('12000001-0000-4000-8000-000000000010', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'Đại học Khoa học Tự nhiên TP.HCM', 'Hệ thống Thông tin', DATE '2022-09-01', DATE '2026-06-30', 3.30, NULL),
    ('12000001-0000-4000-8000-000000000011', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'Đại học Kinh tế Quốc dân', 'Khoa học Máy tính', DATE '2022-09-01', DATE '2026-06-30', 3.45, NULL),
    ('12000001-0000-4000-8000-000000000012', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'Đại học Thương mại', 'Hệ thống Thông tin Quản lý', DATE '2023-09-01', DATE '2027-06-30', 3.05, NULL)
ON CONFLICT (id) DO NOTHING;

-- 12 files (khớp 1-1 với infra/seed/assets/profile-uploads/<uuid>.(pdf|png) & đúng kích thước byte thật!)
INSERT INTO files (id, user_id, filename, content_type, size_bytes, storage_path, purpose, created_at) VALUES
    ('77770001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'aws-cloud-practitioner-an.pdf', 'application/pdf', 84610, '/api/v1/files/77770001-0000-4000-8000-000000000001.pdf', 'CERTIFICATE', TIMESTAMPTZ '2026-08-20 09:00:00+07'),
    ('77770001-0000-4000-8000-000000000002', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'jlpt-n3-an.png', 'image/png', 46220, '/api/v1/files/77770001-0000-4000-8000-000000000002.png', 'CERTIFICATE', TIMESTAMPTZ '2026-09-05 09:00:00+07'),
    ('77770001-0000-4000-8000-000000000003', '797c5663-386b-4e96-9112-6d3e414b4449', 'meta-frontend-binh.pdf', 'application/pdf', 82609, '/api/v1/files/77770001-0000-4000-8000-000000000003.pdf', 'CERTIFICATE', TIMESTAMPTZ '2026-08-18 09:00:00+07'),
    ('77770001-0000-4000-8000-000000000004', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'spring-professional-cuong.pdf', 'application/pdf', 81046, '/api/v1/files/77770001-0000-4000-8000-000000000004.pdf', 'CERTIFICATE', TIMESTAMPTZ '2026-10-25 09:00:00+07'),
    ('77770001-0000-4000-8000-000000000005', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'toeic-780-cuong.pdf', 'application/pdf', 83676, '/api/v1/files/77770001-0000-4000-8000-000000000005.pdf', 'CERTIFICATE', TIMESTAMPTZ '2026-05-12 09:00:00+07'),
    ('77770001-0000-4000-8000-000000000006', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'sql-fundamentals-dung.pdf', 'application/pdf', 79569, '/api/v1/files/77770001-0000-4000-8000-000000000006.pdf', 'CERTIFICATE', TIMESTAMPTZ '2026-07-02 09:00:00+07'),
    ('77770001-0000-4000-8000-000000000007', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'google-ux-giang.pdf', 'application/pdf', 78162, '/api/v1/files/77770001-0000-4000-8000-000000000007.pdf', 'CERTIFICATE', TIMESTAMPTZ '2026-06-16 09:00:00+07'),
    ('77770001-0000-4000-8000-000000000008', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'git-agile-huong.pdf', 'application/pdf', 78180, '/api/v1/files/77770001-0000-4000-8000-000000000008.pdf', 'CERTIFICATE', TIMESTAMPTZ '2026-10-13 09:00:00+07'),
    ('77770002-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'banking-gateway-arch.png', 'image/png', 31828, '/api/v1/files/77770002-0000-4000-8000-000000000001.png', 'EVIDENCE', TIMESTAMPTZ '2026-11-10 10:00:00+07'),
    ('77770002-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', 'ecommerce-ui-preview.png', 'image/png', 27903, '/api/v1/files/77770002-0000-4000-8000-000000000002.png', 'EVIDENCE', TIMESTAMPTZ '2026-11-12 10:00:00+07'),
    ('77770002-0000-4000-8000-000000000003', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'rikkei-jobs-mvp.png', 'image/png', 29583, '/api/v1/files/77770002-0000-4000-8000-000000000003.png', 'EVIDENCE', TIMESTAMPTZ '2026-11-15 10:00:00+07'),
    ('77770002-0000-4000-8000-000000000004', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'analytics-dashboard.png', 'image/png', 27493, '/api/v1/files/77770002-0000-4000-8000-000000000004.png', 'EVIDENCE', TIMESTAMPTZ '2026-11-16 10:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 8 certificates (đủ 8/8 chứng chỉ có file PDF/PNG thật mở/tải được ngay qua /api/v1/files/...)
INSERT INTO certificates (id, user_id, name, issuer, issued_at, expires_at, file_url, file_type) VALUES
    ('13000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'AWS Certified Cloud Practitioner', 'Amazon Web Services', DATE '2026-08-15', DATE '2029-08-15', '/api/v1/files/77770001-0000-4000-8000-000000000001.pdf', 'application/pdf'),
    ('13000001-0000-4000-8000-000000000002', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'JLPT N3 — Năng lực Nhật ngữ', 'Japan Foundation', DATE '2026-09-02', NULL, '/api/v1/files/77770001-0000-4000-8000-000000000002.png', 'image/png'),
    ('13000001-0000-4000-8000-000000000003', '797c5663-386b-4e96-9112-6d3e414b4449', 'Meta Front-End Developer Certificate', 'Meta / Coursera', DATE '2026-08-12', NULL, '/api/v1/files/77770001-0000-4000-8000-000000000003.pdf', 'application/pdf'),
    ('13000001-0000-4000-8000-000000000004', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Spring Certified Professional', 'VMware / Broadcom', DATE '2026-10-20', DATE '2029-10-20', '/api/v1/files/77770001-0000-4000-8000-000000000004.pdf', 'application/pdf'),
    ('13000001-0000-4000-8000-000000000005', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'TOEIC 780', 'ETS', DATE '2026-05-10', DATE '2028-05-10', '/api/v1/files/77770001-0000-4000-8000-000000000005.pdf', 'application/pdf'),
    ('13000001-0000-4000-8000-000000000006', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'SQL Fundamentals', 'Rikkei Academy', DATE '2026-07-01', NULL, '/api/v1/files/77770001-0000-4000-8000-000000000006.pdf', 'application/pdf'),
    ('13000001-0000-4000-8000-000000000007', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'Google UX Design Essentials', 'Google / Coursera', DATE '2026-06-15', NULL, '/api/v1/files/77770001-0000-4000-8000-000000000007.pdf', 'application/pdf'),
    ('13000001-0000-4000-8000-000000000008', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'Git & Agile Collaboration', 'Rikkei Academy', DATE '2026-10-12', NULL, '/api/v1/files/77770001-0000-4000-8000-000000000008.pdf', 'application/pdf')
ON CONFLICT (id) DO NOTHING;

-- 6 internships (5 IOC-2026-B1 + 1 IOC-2026-B2)
INSERT INTO internships (
    id, user_id, batch_id, batch_name, group_name, topic_name, mentor_email,
    start_date, end_date, final_score, synced_at, job_id, job_title, company_name,
    mentor_id, source, status, removed_at, removal_reason
) VALUES
    ('14000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', 'Nhóm 01 - Java Banking Gateway', 'Xây dựng cổng thanh toán an toàn cho hệ thống tài chính', 'mentor1@rikkeijobs.test', DATE '2026-09-15', DATE '2026-12-07', 85.50, NOW(), 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway', 'Công ty Cổ phần Rikkeisoft', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'PM', 'ACTIVE', NULL, NULL),
    ('14000001-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', 'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', 'Nhóm 02 - Rikkei E-Commerce UI', 'Xây dựng giao diện sàn thương mại điện tử chuyên biệt', 'mentor1@rikkeijobs.test', DATE '2026-09-15', DATE '2026-12-07', 81.00, NOW(), 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway', 'Công ty Cổ phần Rikkeisoft', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'PM', 'ACTIVE', NULL, NULL),
    ('14000001-0000-4000-8000-000000000003', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', 'Nhóm 01 - Java Banking Gateway', 'Xây dựng kiến trúc Microservices cho Rikkei Jobs MVP', 'mentor1@rikkeijobs.test', DATE '2026-09-15', DATE '2026-12-07', 91.00, NOW(), 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway', 'Công ty Cổ phần Rikkeisoft', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'PM', 'ACTIVE', NULL, NULL),
    ('14000001-0000-4000-8000-000000000004', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', 'Nhóm 01 - Java Banking Gateway', 'Hỗ trợ truy vấn báo cáo giao dịch và viết test', 'mentor1@rikkeijobs.test', DATE '2026-09-15', DATE '2026-12-07', 62.00, NOW(), 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway', 'Công ty Cổ phần Rikkeisoft', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'PM', 'ACTIVE', NULL, NULL),
    ('14000001-0000-4000-8000-000000000005', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', 'Nhóm 05 - Digital Solutions Frontend', 'Xây dựng dashboard phân tích vận hành doanh nghiệp', 'mentor2@rikkeijobs.test', DATE '2026-09-15', DATE '2026-12-07', 84.00, NOW(), 'd0000000-0000-4000-8000-000000000093', 'Thực tập IOC B1 — Frontend Analytics', 'Rikkei Digital Solutions', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'PM', 'ACTIVE', NULL, NULL),
    ('14000001-0000-4000-8000-000000000006', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'IOC-2026-B2', 'Đợt thực tập IOC Mùa Đông 2026', 'Nhóm 03 - IOC B2 Fullstack', 'Phát triển module quản lý ứng tuyển IOC B2', 'mentor1@rikkeijobs.test', DATE '2026-12-15', DATE '2027-03-08', NULL, NOW(), 'd0000000-0000-4000-8000-000000000092', 'Thực tập IOC B2 — Backend / Fullstack', 'Công ty Cổ phần Rikkeisoft', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'INTERNAL', 'ACTIVE', NULL, NULL)
ON CONFLICT (id) DO NOTHING;

-- 13 internship_tasks (khớp 1-1 mock/data/pm.json)
INSERT INTO internship_tasks (id, internship_id, title, accepted_score, accepted_at) VALUES
    ('14100001-0000-4000-8000-000000000001', '14000001-0000-4000-8000-000000000001', 'Phân tích và thiết kế mô hình thực thể ERD', 90.00, TIMESTAMPTZ '2026-10-10 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000002', '14000001-0000-4000-8000-000000000001', 'Xây dựng RESTful API xử lý thanh toán và đối soát', 85.00, TIMESTAMPTZ '2026-10-22 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000003', '14000001-0000-4000-8000-000000000001', 'Viết Unit Test độ bao phủ 80% bằng Mockito', 82.00, TIMESTAMPTZ '2026-11-05 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000004', '14000001-0000-4000-8000-000000000002', 'Thiết kế Responsive UI với Tailwind CSS', 85.00, TIMESTAMPTZ '2026-10-12 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000005', '14000001-0000-4000-8000-000000000002', 'Tích hợp state management và giỏ hàng thời gian thực', 78.00, TIMESTAMPTZ '2026-10-28 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000006', '14000001-0000-4000-8000-000000000003', 'Xây dựng kiến trúc Microservices và API Gateway', 95.00, TIMESTAMPTZ '2026-10-15 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000007', '14000001-0000-4000-8000-000000000003', 'Tích hợp Transactional Outbox và xử lý retry', 90.00, TIMESTAMPTZ '2026-10-28 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000008', '14000001-0000-4000-8000-000000000003', 'Xây dựng kiểm thử tự động tích hợp', 88.00, TIMESTAMPTZ '2026-11-12 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000009', '14000001-0000-4000-8000-000000000004', 'Viết truy vấn SQL báo cáo giao dịch cơ bản', 60.00, TIMESTAMPTZ '2026-10-18 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000010', '14000001-0000-4000-8000-000000000004', 'Bổ sung unit test cho module đối soát', 64.00, TIMESTAMPTZ '2026-11-01 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000011', '14000001-0000-4000-8000-000000000005', 'Thiết kế biểu đồ realtime bằng Recharts', 86.00, TIMESTAMPTZ '2026-10-20 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000012', '14000001-0000-4000-8000-000000000005', 'Tối ưu hiệu năng bảng dữ liệu lớn', 82.00, TIMESTAMPTZ '2026-11-02 17:00:00+07'),
    ('14100001-0000-4000-8000-000000000013', '14000001-0000-4000-8000-000000000006', 'Thiết lập khung giao diện và routing IOC B2', 80.00, TIMESTAMPTZ '2026-12-26 17:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 6 mentor_candidate_assignments
INSERT INTO mentor_candidate_assignments (id, mentor_id, mentor_email, candidate_user_id, batch_id, job_id, source, status, assigned_by, assigned_at, updated_at) VALUES
    ('15000001-0000-4000-8000-000000000001', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'IOC-2026-B1', 'd0000000-0000-4000-8000-000000000091', 'IOC_PM', 'ACTIVE', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NOW()),
    ('15000001-0000-4000-8000-000000000002', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', '797c5663-386b-4e96-9112-6d3e414b4449', 'IOC-2026-B1', 'd0000000-0000-4000-8000-000000000091', 'IOC_PM', 'ACTIVE', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NOW()),
    ('15000001-0000-4000-8000-000000000003', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'IOC-2026-B1', 'd0000000-0000-4000-8000-000000000091', 'IOC_PM', 'ACTIVE', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NOW()),
    ('15000001-0000-4000-8000-000000000004', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'IOC-2026-B1', 'd0000000-0000-4000-8000-000000000091', 'IOC_PM', 'ACTIVE', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NOW()),
    ('15000001-0000-4000-8000-000000000005', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'mentor2@rikkeijobs.test', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'IOC-2026-B1', 'd0000000-0000-4000-8000-000000000093', 'IOC_PM', 'ACTIVE', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NOW()),
    ('15000001-0000-4000-8000-000000000006', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'IOC-2026-B2', 'd0000000-0000-4000-8000-000000000092', 'INTERNAL_IOC', 'ACTIVE', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-15 08:30:00+07', NOW())
ON CONFLICT (id) DO NOTHING;

-- 7 portfolio_projects + 4 portfolio_media
INSERT INTO portfolio_projects (
    id, user_id, source, source_ref, name, role, internship_id, description, tech_stack,
    repo_url, demo_url, start_date, end_date, visible, sort_order, created_at, updated_at
) VALUES
    ('16000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'IOC', 'IOC-2026-B1-G01', 'Java Banking Gateway', 'Backend Developer', '14000001-0000-4000-8000-000000000001', 'Cổng thanh toán và đối soát giao dịch trên Spring Boot 3, PostgreSQL và Mockito.', 'Java 17, Spring Boot, PostgreSQL, Docker, Mockito', 'https://github.com/rikkei-demo/banking-gateway', 'https://demo.rikkeijobs.test/banking-gateway', DATE '2026-09-15', DATE '2026-12-07', TRUE, 1, TIMESTAMPTZ '2026-11-10 10:00:00+07', NOW()),
    ('16000001-0000-4000-8000-000000000002', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'SELF', 'self-order-hub', 'Microservice Order Hub', 'Fullstack Author', NULL, 'Hệ thống đặt hàng tách microservices sử dụng Redis Cache, JWT và Docker Compose.', 'Java 17, Spring Security, Redis, Docker Compose', 'https://github.com/rikkei-demo/order-hub', NULL, DATE '2026-06-01', DATE '2026-08-30', TRUE, 2, TIMESTAMPTZ '2026-09-01 10:00:00+07', NOW()),
    ('16000001-0000-4000-8000-000000000003', '797c5663-386b-4e96-9112-6d3e414b4449', 'IOC', 'IOC-2026-B1-G02', 'Rikkei E-Commerce UI', 'Frontend Developer', '14000001-0000-4000-8000-000000000002', 'Giao diện sàn TMĐT responsive với giỏ hàng realtime và quản lý state tối ưu.', 'React 19, TypeScript, Tailwind CSS', 'https://github.com/rikkei-demo/ecommerce-ui', NULL, DATE '2026-09-15', DATE '2026-12-07', TRUE, 1, TIMESTAMPTZ '2026-11-12 10:00:00+07', NOW()),
    ('16000001-0000-4000-8000-000000000004', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'IOC', 'IOC-2026-B1-G03', 'Rikkei Jobs MVP', 'Tech Lead / Fullstack', '14000001-0000-4000-8000-000000000003', 'Nền tảng kết nối tuyển dụng 11 microservices, API Gateway và Outbox Pattern.', 'Java 17, Spring Cloud Gateway, React 19, PostgreSQL', 'https://github.com/rikkei-demo/rikkei-jobs-mvp', NULL, DATE '2026-09-15', DATE '2026-12-07', TRUE, 1, TIMESTAMPTZ '2026-11-15 10:00:00+07', NOW()),
    ('16000001-0000-4000-8000-000000000005', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'IOC', 'IOC-2026-B1-G05', 'Enterprise Analytics Dashboard', 'Frontend Developer', '14000001-0000-4000-8000-000000000005', 'Dashboard phân tích phễu tuyển dụng realtime bằng Recharts và bảng dữ liệu lớn.', 'React, TypeScript, Recharts', 'https://github.com/rikkei-demo/analytics-ui', NULL, DATE '2026-09-15', DATE '2026-12-07', TRUE, 1, TIMESTAMPTZ '2026-11-16 10:00:00+07', NOW()),
    ('16000001-0000-4000-8000-000000000006', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'SELF', 'self-library-api', 'Quản lý Thư viện REST API', 'Backend Developer', NULL, 'Ứng dụng CRUD quản lý mượn trả sách viết bằng Spring Boot & SQL.', 'Java, Spring Boot, MySQL', 'https://github.com/rikkei-demo/library-api', NULL, DATE '2026-07-01', DATE '2026-08-20', TRUE, 1, TIMESTAMPTZ '2026-08-25 10:00:00+07', NOW()),
    ('16000001-0000-4000-8000-000000000007', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'SELF', 'self-todo-api', 'Task Tracker API', 'Backend Developer', NULL, 'API quản lý công việc cá nhân hỗ trợ JWT cơ bản.', 'Java, Spring Boot, PostgreSQL', NULL, NULL, DATE '2026-08-01', DATE '2026-09-20', TRUE, 1, TIMESTAMPTZ '2026-09-25 10:00:00+07', NOW())
ON CONFLICT (id) DO NOTHING;

INSERT INTO portfolio_media (id, project_id, url, media_type, sort_order, created_at) VALUES
    ('16100001-0000-4000-8000-000000000001', '16000001-0000-4000-8000-000000000001', '/api/v1/files/77770002-0000-4000-8000-000000000001.png', 'IMAGE', 1, TIMESTAMPTZ '2026-11-10 10:05:00+07'),
    ('16100001-0000-4000-8000-000000000002', '16000001-0000-4000-8000-000000000003', '/api/v1/files/77770002-0000-4000-8000-000000000002.png', 'IMAGE', 1, TIMESTAMPTZ '2026-11-12 10:05:00+07'),
    ('16100001-0000-4000-8000-000000000003', '16000001-0000-4000-8000-000000000004', '/api/v1/files/77770002-0000-4000-8000-000000000003.png', 'IMAGE', 1, TIMESTAMPTZ '2026-11-15 10:05:00+07'),
    ('16100001-0000-4000-8000-000000000004', '16000001-0000-4000-8000-000000000005', '/api/v1/files/77770002-0000-4000-8000-000000000004.png', 'IMAGE', 1, TIMESTAMPTZ '2026-11-16 10:05:00+07')
ON CONFLICT (id) DO NOTHING;

-- 11 cvs (đủ 11/11 CV có cặp PDF đầy đủ + bản công khai trong profile-uploads/cvs/)
INSERT INTO cvs (id, user_id, title, target_position, template, public_token, is_public, pdf_url, created_at, updated_at) VALUES
    ('11000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'CV Java Backend — Nguyễn Văn An', 'Java Backend Developer', 'RIKKEI_STANDARD', 'demo-cv-an-public-0001', TRUE, 'cvs/11000001-0000-4000-8000-000000000001.pdf', TIMESTAMPTZ '2026-12-01 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000011', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'CV Fullstack (Bản nháp) — Nguyễn Văn An', 'Fullstack Engineer', 'RIKKEI_STANDARD', 'demo-cv-an-draft-0011', FALSE, 'cvs/11000001-0000-4000-8000-000000000011.pdf', TIMESTAMPTZ '2026-12-20 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', 'CV React Frontend — Trần Thị Bình', 'React Frontend Developer', 'RIKKEI_STANDARD', 'demo-cv-binh-public-0002', TRUE, 'cvs/11000001-0000-4000-8000-000000000002.pdf', TIMESTAMPTZ '2026-12-02 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000003', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'CV Fullstack Engineer — Lê Hoàng Cường', 'Fullstack Software Engineer', 'RIKKEI_STANDARD', 'demo-cv-cuong-public-0003', TRUE, 'cvs/11000001-0000-4000-8000-000000000003.pdf', TIMESTAMPTZ '2026-12-03 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000004', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'CV Java Backend Intern — Phạm Thu Dung', 'Java Backend Intern', 'RIKKEI_STANDARD', 'demo-cv-dung-0004', TRUE, 'cvs/11000001-0000-4000-8000-000000000004.pdf', TIMESTAMPTZ '2026-12-04 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000005', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'CV Frontend Engineer — Vũ Đức Giang', 'Frontend Engineer', 'RIKKEI_STANDARD', 'demo-cv-giang-public-0005', TRUE, 'cvs/11000001-0000-4000-8000-000000000005.pdf', TIMESTAMPTZ '2026-12-05 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000006', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'CV Fullstack Intern — Đỗ Thị Hương', 'Fullstack Intern', 'RIKKEI_STANDARD', 'demo-cv-huong-0006', TRUE, 'cvs/11000001-0000-4000-8000-000000000006.pdf', TIMESTAMPTZ '2026-12-06 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000007', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'CV Java Backend — Hoàng Văn Hải', 'Java Backend Junior', 'RIKKEI_STANDARD', 'demo-cv-hai-0007', FALSE, 'cvs/11000001-0000-4000-8000-000000000007.pdf', TIMESTAMPTZ '2026-12-07 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000008', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'CV QA Automation — Bùi Thị Khánh', 'QA Automation Engineer', 'RIKKEI_STANDARD', 'demo-cv-khanh-0008', FALSE, 'cvs/11000001-0000-4000-8000-000000000008.pdf', TIMESTAMPTZ '2026-12-08 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000009', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'CV Java Fullstack — Đặng Quốc Khánh', 'Java Fullstack Developer', 'RIKKEI_STANDARD', 'demo-cv-dkhanh-0009', TRUE, 'cvs/11000001-0000-4000-8000-000000000009.pdf', TIMESTAMPTZ '2026-12-09 09:00:00+07', NOW()),
    ('11000001-0000-4000-8000-000000000010', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'CV Data Analytics — Ngô Mai Linh', 'Data Analytics Intern', 'RIKKEI_STANDARD', 'demo-cv-linh-0010', FALSE, 'cvs/11000001-0000-4000-8000-000000000010.pdf', TIMESTAMPTZ '2026-12-10 09:00:00+07', NOW())
ON CONFLICT (id) DO NOTHING;

-- cv_sections: đủ 7 loại (SUMMARY, SKILLS, EDUCATION, PROJECTS, CERTIFICATES, INTERNSHIP, BADGES) cho 11 CV
INSERT INTO cv_sections (id, cv_id, section_type, item_ids, included, sort_order)
SELECT
    ('11100001-0000-4000-8000-' || lpad((cv_idx * 10 + sec.ord)::text, 12, '0'))::uuid,
    cv_id,
    sec.stype,
    '[]'::jsonb,
    TRUE,
    sec.ord
FROM (VALUES
    (1, '11000001-0000-4000-8000-000000000001'::uuid),
    (2, '11000001-0000-4000-8000-000000000011'::uuid),
    (3, '11000001-0000-4000-8000-000000000002'::uuid),
    (4, '11000001-0000-4000-8000-000000000003'::uuid),
    (5, '11000001-0000-4000-8000-000000000004'::uuid),
    (6, '11000001-0000-4000-8000-000000000005'::uuid),
    (7, '11000001-0000-4000-8000-000000000006'::uuid),
    (8, '11000001-0000-4000-8000-000000000007'::uuid),
    (9, '11000001-0000-4000-8000-000000000008'::uuid),
    (10, '11000001-0000-4000-8000-000000000009'::uuid),
    (11, '11000001-0000-4000-8000-000000000010'::uuid)
) AS c(cv_idx, cv_id)
CROSS JOIN (VALUES
    (1, 'SUMMARY'), (2, 'SKILLS'), (3, 'BADGES'), (4, 'INTERNSHIP'),
    (5, 'PROJECTS'), (6, 'EDUCATION'), (7, 'CERTIFICATES')
) AS sec(ord, stype)
ON CONFLICT (cv_id, section_type) DO NOTHING;

-- 10 profile_reviews (action IN SUBMIT | APPROVE | REJECT | WITHDRAW)
INSERT INTO profile_reviews (id, user_id, action, reason, actor_id, created_at) VALUES
    ('17000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'APPROVE', 'Hồ sơ và chứng chỉ rõ ràng, đã xác thực thực tập IOC-2026-B1.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-11-12 09:00:00+07'),
    ('17000001-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', 'APPROVE', 'Đủ điều kiện công khai tìm kiếm việc làm.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-11-14 09:00:00+07'),
    ('17000001-0000-4000-8000-000000000003', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'APPROVE', 'Hồ sơ xuất sắc, đạt tiêu chuẩn công khai.', '11543763-075b-4fac-a197-c106523d1b1a', TIMESTAMPTZ '2026-11-15 09:00:00+07'),
    ('17000001-0000-4000-8000-000000000004', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'APPROVE', 'Đã xác thực thông tin cơ bản.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-11-16 09:00:00+07'),
    ('17000001-0000-4000-8000-000000000005', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'APPROVE', 'Hồ sơ hợp lệ.', '11543763-075b-4fac-a197-c106523d1b1a', TIMESTAMPTZ '2026-11-17 09:00:00+07'),
    ('17000001-0000-4000-8000-000000000006', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'APPROVE', 'Đủ điều kiện tham gia IOC B2.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-03 09:00:00+07'),
    ('17000001-0000-4000-8000-000000000007', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'APPROVE', 'Đã kiểm tra thông tin học vấn.', '11543763-075b-4fac-a197-c106523d1b1a', TIMESTAMPTZ '2026-12-09 09:00:00+07'),
    ('17000001-0000-4000-8000-000000000008', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'SUBMIT', 'Ứng viên gửi yêu cầu duyệt công khai hồ sơ.', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', TIMESTAMPTZ '2026-12-28 14:00:00+07'),
    ('17000001-0000-4000-8000-000000000009', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'REJECT', 'Thiếu minh chứng dự án thực tế và thông tin học vấn chưa đầy đủ.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-10 15:00:00+07'),
    ('17000001-0000-4000-8000-000000000010', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'WITHDRAW', 'Ứng viên tạm rút đồng ý công khai để cập nhật CV.', '7d26abe3-98c9-4af8-a904-e57f81783d54', TIMESTAMPTZ '2026-12-15 11:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 4 profile_edits
INSERT INTO profile_edits (id, user_id, field, old_value, new_value, reason, staff_id, created_at) VALUES
    ('17100001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'headline', 'Java Intern', 'Java Backend Developer (Fresher / Junior)', 'Chuẩn hóa tiêu đề sau khi hoàn thành IOC-2026-B1.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-08 09:30:00+07'),
    ('17100001-0000-4000-8000-000000000002', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'class_code', 'JV-2026-00', 'JV-2026-01', 'Chỉnh mã lớp khớp hệ thống LMS.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-11-15 10:00:00+07'),
    ('17100001-0000-4000-8000-000000000003', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'headline', 'Student', 'Fullstack Intern — Đang thực tập IOC-2026-B2', 'Cập nhật vai trò IOC B2.', '11543763-075b-4fac-a197-c106523d1b1a', TIMESTAMPTZ '2026-12-16 09:00:00+07'),
    ('17100001-0000-4000-8000-000000000004', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'course_name', 'DA', 'Khóa đào tạo Data Analytics', 'Chuẩn hóa tên khóa học hiển thị.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-06 09:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 2 sync_runs + 6 sync_run_sources
INSERT INTO sync_runs (id, started_at, completed_at, status, error, trigger, user_id, finished_at, counts) VALUES
    ('18000001-0000-4000-8000-000000000001', NOW() - interval '10 minutes', NOW() - interval '9 minutes', 'SUCCESS', NULL, 'MANUAL', '7f07e166-c18f-41c0-9e4c-083c62812272', NOW() - interval '9 minutes', '{"lms":10,"exam":10,"pm":6}'::jsonb),
    ('18000001-0000-4000-8000-000000000002', TIMESTAMPTZ '2026-12-20 01:00:00+07', TIMESTAMPTZ '2026-12-20 01:00:40+07', 'PARTIAL', 'Timeout kết nối PM thử nghiệm', 'NIGHTLY', NULL, TIMESTAMPTZ '2026-12-20 01:00:40+07', '{"lms":10,"exam":10,"pm":0}'::jsonb)
ON CONFLICT (id) DO NOTHING;

SELECT (to_regclass('public.sync_run_sources') IS NOT NULL) AS has_sync_run_sources \gset
\if :has_sync_run_sources
INSERT INTO sync_run_sources (id, run_id, source, status, started_at, completed_at, records_processed, error) VALUES
    ('18100001-0000-4000-8000-000000000001', '18000001-0000-4000-8000-000000000001', 'LMS', 'SUCCESS', NOW() - interval '10 minutes', NOW() - interval '9 minutes 40 seconds', 10, NULL),
    ('18100001-0000-4000-8000-000000000002', '18000001-0000-4000-8000-000000000001', 'EXAM', 'SUCCESS', NOW() - interval '9 minutes 40 seconds', NOW() - interval '9 minutes 20 seconds', 10, NULL),
    ('18100001-0000-4000-8000-000000000003', '18000001-0000-4000-8000-000000000001', 'PM', 'SUCCESS', NOW() - interval '9 minutes 20 seconds', NOW() - interval '9 minutes', 6, NULL),
    ('18100001-0000-4000-8000-000000000004', '18000001-0000-4000-8000-000000000002', 'LMS', 'SUCCESS', TIMESTAMPTZ '2026-12-20 01:00:00+07', TIMESTAMPTZ '2026-12-20 01:00:15+07', 10, NULL),
    ('18100001-0000-4000-8000-000000000005', '18000001-0000-4000-8000-000000000002', 'EXAM', 'SUCCESS', TIMESTAMPTZ '2026-12-20 01:00:15+07', TIMESTAMPTZ '2026-12-20 01:00:30+07', 10, NULL),
    ('18100001-0000-4000-8000-000000000006', '18000001-0000-4000-8000-000000000002', 'PM', 'FAILED', TIMESTAMPTZ '2026-12-20 01:00:30+07', TIMESTAMPTZ '2026-12-20 01:00:40+07', 0, 'Connection timeout (read timed out)')
ON CONFLICT (run_id, source) DO NOTHING;
\endif

-- 27 external_records (synced_at = NOW() & khớp 1-1 mock/data/{lms,exam,pm}.json cho std-001..std-010)
INSERT INTO external_records (id, user_id, source, source_key, payload, synced_at) VALUES
    ('19000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'LMS', 'std-001', '{"lmsUserId":"std-001","classCode":"JV-2026-01","results":[{"subjectCode":"JV-01","score":8.8},{"subjectCode":"DB-01","score":8.2},{"subjectCode":"SB-01","score":8.5},{"subjectCode":"GIT-01","score":8.4}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', 'LMS', 'std-002', '{"lmsUserId":"std-002","classCode":"FE-2026-01","results":[{"subjectCode":"FE-01","score":8.6},{"subjectCode":"JS-01","score":8.2},{"subjectCode":"RC-01","score":8.3},{"subjectCode":"TS-01","score":7.6}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000003', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'LMS', 'std-003', '{"lmsUserId":"std-003","classCode":"FS-2026-01","results":[{"subjectCode":"JV-01","score":9.2},{"subjectCode":"SB-01","score":8.9},{"subjectCode":"RC-01","score":8.5},{"subjectCode":"DB-01","score":8.6}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000004', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'LMS', 'std-004', '{"lmsUserId":"std-004","classCode":"JV-2026-01","results":[{"subjectCode":"JV-01","score":6.5},{"subjectCode":"SB-01","score":5.2},{"subjectCode":"DB-01","score":5.5},{"subjectCode":"DK-01","score":3.8}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000005', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'LMS', 'std-005', '{"lmsUserId":"std-005","classCode":"FE-2026-01","results":[{"subjectCode":"RC-01","score":8.6},{"subjectCode":"TS-01","score":8.2},{"subjectCode":"JS-01","score":8.4},{"subjectCode":"FE-01","score":8.5}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000006', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'LMS', 'std-006', '{"lmsUserId":"std-006","classCode":"FE-2026-02","results":[{"subjectCode":"JV-01","score":7.8},{"subjectCode":"SB-01","score":7.5},{"subjectCode":"RC-01","score":8.1},{"subjectCode":"GIT-01","score":8.2}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000007', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'LMS', 'std-007', '{"lmsUserId":"std-007","classCode":"JV-2026-02","results":[{"subjectCode":"JV-01","score":7.4},{"subjectCode":"SB-01","score":7.0},{"subjectCode":"DB-01","score":7.2}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000008', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'LMS', 'std-008', '{"lmsUserId":"std-008","classCode":"QA-2026-01","results":[{"subjectCode":"QA-01","score":7.6},{"subjectCode":"QA-02","score":6.8},{"subjectCode":"DB-01","score":6.5}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000009', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'LMS', 'std-009', '{"lmsUserId":"std-009","classCode":"JV-2026-02","results":[{"subjectCode":"JV-01","score":8.4},{"subjectCode":"SB-01","score":8.0},{"subjectCode":"DB-01","score":7.8},{"subjectCode":"GIT-01","score":8.1}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000010', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'LMS', 'std-010', '{"lmsUserId":"std-010","classCode":"DA-2026-01","results":[{"subjectCode":"PY-01","score":6.2},{"subjectCode":"DB-01","score":6.4}]}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000011', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'EXAM', 'std-001', '{"examCode":"EXAM-JV-2026","JV-01":88,"DB-01":82,"SB-01":85}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000012', '797c5663-386b-4e96-9112-6d3e414b4449', 'EXAM', 'std-002', '{"FE-01":84,"JS-01":82,"RC-01":83}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000013', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'EXAM', 'std-003', '{"JV-01":92,"SB-01":89,"RC-01":85}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000014', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'EXAM', 'std-004', '{"JV-01":65,"SB-01":52,"DB-01":55}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000015', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'EXAM', 'std-005', '{"RC-01":86,"TS-01":82}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000016', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'EXAM', 'std-006', '{"JV-01":78,"RC-01":81}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000017', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'EXAM', 'std-007', '{"JV-01":74,"DB-01":72}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000018', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'EXAM', 'std-008', '{"QA-01":76,"DB-01":65}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000019', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'EXAM', 'std-009', '{"JV-01":84,"SB-01":80}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000020', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'EXAM', 'std-010', '{"DB-01":64}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000021', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'PM', 'std-001:IOC-2026-B1', '{"batchId":"IOC-2026-B1","finalScore":85.5,"groupName":"Nhóm 01 - Java Banking Gateway"}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000022', '797c5663-386b-4e96-9112-6d3e414b4449', 'PM', 'std-002:IOC-2026-B1', '{"batchId":"IOC-2026-B1","finalScore":81.0,"groupName":"Nhóm 02 - Rikkei E-Commerce UI"}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000023', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'PM', 'std-003:IOC-2026-B1', '{"batchId":"IOC-2026-B1","finalScore":91.0,"groupName":"Nhóm 01 - Java Banking Gateway"}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000024', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'PM', 'std-004:IOC-2026-B1', '{"batchId":"IOC-2026-B1","finalScore":62.0,"groupName":"Nhóm 01 - Java Banking Gateway"}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000025', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'PM', 'std-005:IOC-2026-B1', '{"batchId":"IOC-2026-B1","finalScore":84.0,"groupName":"Nhóm 05 - Digital Solutions Frontend"}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000026', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'PM', 'std-006:IOC-2026-B2', '{"batchId":"IOC-2026-B2","finalScore":null,"groupName":"Nhóm 03 - IOC B2 Fullstack"}'::jsonb, NOW()),
    ('19000001-0000-4000-8000-000000000027', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'PM', 'std-006:IOC-2026-B1', '{"batchId":"IOC-2026-B1","finalScore":86.0,"groupName":"Nhóm 05 - Digital Solutions Frontend"}'::jsonb, NOW())
ON CONFLICT (source, source_key) DO NOTHING;

-- 1 manual_override (chứng minh auto-sync không ghi đè chỉnh tay)
INSERT INTO manual_overrides (id, record_id, field, value, reason, staff_id, created_at) VALUES (
    '19100001-0000-4000-8000-000000000001',
    '19000001-0000-4000-8000-000000000021',
    'finalScore',
    '85.5',
    'Xác nhận điểm nghiệm thu chính thức sau buổi bảo vệ bổ sung IOC-2026-B1.',
    'febb9201-6c38-4ee4-a293-4144ef2c6142',
    TIMESTAMPTZ '2026-12-08 10:00:00+07'
) ON CONFLICT (record_id, field) DO NOTHING;

-- 3 contact_requests (hr2->candidate2 PENDING, hr3->candidate3 APPROVED, hr4->candidate4 REJECTED)
INSERT INTO contact_requests (
    id, company_id, hr_id, user_id, job_id, reason, reject_reason, status,
    reviewed_by, reviewed_at, created_at, updated_at, version
) VALUES
    ('1a000001-0000-4000-8000-000000000001', '22222222-2222-4222-8222-222222222222', '3a69019f-9dbf-468e-be8c-d59b845ca555', '797c5663-386b-4e96-9112-6d3e414b4449', 'd0000000-0000-4000-8000-000000000004', 'Rikkei Digital Solutions mong muốn liên hệ trao đổi cơ hội React Frontend Developer.', NULL, 'PENDING', NULL, NULL, TIMESTAMPTZ '2026-12-29 09:00:00+07', NOW(), 0),
    ('1a000001-0000-4000-8000-000000000002', '33333333-3333-4333-8333-333333333333', '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'd0000000-0000-4000-8000-000000000005', 'FPT Software Enterprise quan tâm hồ sơ Fullstack của bạn.', NULL, 'APPROVED', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', TIMESTAMPTZ '2026-12-26 14:00:00+07', TIMESTAMPTZ '2026-12-25 10:00:00+07', TIMESTAMPTZ '2026-12-26 14:00:00+07', 0),
    ('1a000001-0000-4000-8000-000000000003', '44444444-4444-4444-8444-444444444444', '43bfec68-1546-4b8d-a501-c18fe69a01e5', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'd0000000-0000-4000-8000-000000000007', 'Mời trao đổi vị trí Mobile/Backend tại Viettel Solutions.', 'Em đang tập trung hoàn thành khóa học bổ sung Docker & Spring Boot trước khi phỏng vấn.', 'REJECTED', 'f848319f-9e6e-4815-a697-2fe2400fd32f', TIMESTAMPTZ '2026-12-27 16:00:00+07', TIMESTAMPTZ '2026-12-26 09:00:00+07', TIMESTAMPTZ '2026-12-27 16:00:00+07', 0)
ON CONFLICT (id) DO NOTHING;

-- 3 contact_access_logs (CHECK: via IN ('APPLICATION', 'APPROVED_REQUEST'))
INSERT INTO contact_access_logs (id, company_id, hr_id, user_id, via, created_at) VALUES
    ('1a100001-0000-4000-8000-000000000001', '11111111-1111-4111-8111-111111111111', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'APPLICATION', TIMESTAMPTZ '2026-12-21 10:00:00+07'),
    ('1a100001-0000-4000-8000-000000000002', '11111111-1111-4111-8111-111111111111', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', '797c5663-386b-4e96-9112-6d3e414b4449', 'APPLICATION', TIMESTAMPTZ '2026-12-22 10:00:00+07'),
    ('1a100001-0000-4000-8000-000000000003', '33333333-3333-4333-8333-333333333333', '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'APPROVED_REQUEST', TIMESTAMPTZ '2026-12-26 14:05:00+07')
ON CONFLICT (id) DO NOTHING;
