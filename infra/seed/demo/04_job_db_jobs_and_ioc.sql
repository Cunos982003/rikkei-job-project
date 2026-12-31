-- =============================================================================
-- DEMO SEED 04: job_db — 17 JDs (PUBLIC/PRIVATE + owner_hr_id), job_skills,
-- internal_internship_proposals (4), enrolled_candidates (5), shortlists (4),
-- invitations (3), saved_jobs (6), job_views (45), company_actions (4),
-- complaint_execution_logs (1), intern_disciplinary_restrictions (1)
-- Data-only. Dùng UUID skill chuẩn từ assessment_db (JAVA_CORE canonical).
-- =============================================================================

INSERT INTO jobs (
    id, company_id, title, position, level, type, quantity, city, address, work_mode,
    salary_min, salary_max, description, requirements, benefits, deadline, status,
    rejected_reason, created_by, owner_hr_id, reviewed_by, reviewed_at,
    visibility, assigned_mentor_id, assigned_mentor_email, assigned_mentor_name,
    ioc_batch_id, ioc_batch_name, preferred_batch, duration_weeks, version, created_at, updated_at
) VALUES
    -- PUBLIC APPROVED (9 JD, deadline >= 2027-02-28 an toàn với JobExpiryScheduler)
    ('d0000000-0000-4000-8000-000000000001', '11111111-1111-4111-8111-111111111111',
     'Java Backend Developer (Fresher / Junior)', 'Java Backend Developer', 'FRESHER', 'FULLTIME', 3,
     'Hà Nội', 'Tầng 21, Tòa nhà Handico, Nam Từ Liêm', 'HYBRID', 12000000, 22000000,
     'Tham gia phát triển hệ thống microservices tài chính - ngân hàng sử dụng Java 17, Spring Boot và PostgreSQL.',
     'Nắm vững Java Core, Spring Boot, SQL/PostgreSQL, REST API, Git. Ưu tiên ứng viên hoàn thành thực tập IOC.',
     'Thưởng tháng 13, bảo hiểm sức khỏe cao cấp, đào tạo nội bộ & hỗ trợ thi chứng chỉ AWS.',
     DATE '2027-02-28', 'APPROVED', NULL, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25',
     'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-12-01 09:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-11-28 08:30:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000002', '11111111-1111-4111-8111-111111111111',
     'React Frontend Developer', 'Frontend Developer', 'JUNIOR', 'FULLTIME', 2,
     'Đà Nẵng', 'Tầng 12, Tòa nhà FHome, Hải Châu', 'HYBRID', 14000000, 24000000,
     'Xây dựng giao diện SPA hiện đại trên React 19, TypeScript và Tailwind CSS cho nền tảng tuyển dụng.',
     'Thành thạo React, TypeScript, JavaScript ES6+, HTML/CSS. Biết tối ưu hiệu năng UI và kiểm thử.',
     'Lương tháng 13, nghỉ phép 15 ngày/năm, môi trường linh hoạt.',
     DATE '2027-02-28', 'APPROVED', NULL, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25',
     'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-12-02 09:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-11-29 08:30:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000003', '11111111-1111-4111-8111-111111111111',
     'Fullstack Engineer (Java + React)', 'Fullstack Engineer', 'JUNIOR', 'FULLTIME', 2,
     'Hà Nội', 'Tầng 21, Tòa nhà Handico, Nam Từ Liêm', 'ONSITE', 16000000, 28000000,
     'Phụ trách trọn vòng đời tính năng từ API Spring Boot đến giao diện React cho dự án khách hàng Nhật.',
     'Kinh nghiệm Java Core, Spring Boot, React, SQL và làm việc nhóm Agile.',
     'Phụ cấp tiếng Nhật JLPT N3+, du lịch thường niên, đánh giá tăng lương 2 lần/năm.',
     DATE '2027-03-15', 'APPROVED', NULL, '5326dd94-3eef-481a-ab1c-1067d9697875', '5326dd94-3eef-481a-ab1c-1067d9697875',
     'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-12-05 10:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-03 09:00:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000004', '22222222-2222-4222-8222-222222222222',
     'DevOps Engineer (Junior)', 'DevOps Engineer', 'JUNIOR', 'FULLTIME', 2,
     'Đà Nẵng', '16 Lý Thường Kiệt, Hải Châu', 'REMOTE', 15000000, 26000000,
     'Vận hành pipeline CI/CD GitHub Actions, Docker Compose và hệ thống giám sát Grafana/Loki/Tempo.',
     'Hiểu biết Docker, Linux/Bash, CI/CD và cơ bản về Kubernetes.',
     'Làm việc remote 100%, hỗ trợ thiết bị và ngân sách chứng chỉ Cloud.',
     DATE '2027-03-15', 'APPROVED', NULL, '3a69019f-9dbf-468e-be8c-d59b845ca555', '3a69019f-9dbf-468e-be8c-d59b845ca555',
     'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-12-06 09:30:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-04 08:30:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000005', '33333333-3333-4333-8333-333333333333',
     'QA Automation Engineer', 'QA Engineer', 'FRESHER', 'FULLTIME', 3,
     'Hà Nội', '17 Duy Tân, Cầu Giấy', 'ONSITE', 10000000, 18000000,
     'Thiết kế kịch bản kiểm thử tự động API & Web bằng Selenium/Playwright và viết truy vấn SQL kiểm chứng.',
     'Nắm vững quy trình kiểm thử, SQL cơ bản, Git. Có kinh nghiệm Selenium là lợi thế.',
     'Chế độ bảo hiểm FPT Care, cơ hội onsite nước ngoài.',
     DATE '2027-03-31', 'APPROVED', NULL, '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee', '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee',
     'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-12-07 10:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-05 11:00:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000006', '22222222-2222-4222-8222-222222222222',
     'Data Engineer Fresher', 'Data Engineer', 'FRESHER', 'FULLTIME', 2,
     'Đà Nẵng', '16 Lý Thường Kiệt, Hải Châu', 'HYBRID', 11000000, 19000000,
     'Xây dựng pipeline ETL dữ liệu tuyển dụng, tối ưu truy vấn PostgreSQL và dashboard phân tích.',
     'Nền tảng SQL, Python và tư duy mô hình hóa dữ liệu tốt.',
     'Thưởng dự án, mentoring 1-1 cùng Tech Lead dữ liệu.',
     DATE '2027-03-15', 'APPROVED', NULL, '3a69019f-9dbf-468e-be8c-d59b845ca555', '3a69019f-9dbf-468e-be8c-d59b845ca555',
     'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-12-08 09:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-06 10:00:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000007', '44444444-4444-4444-8444-444444444444',
     'Mobile React Native Developer', 'Mobile Developer', 'JUNIOR', 'FULLTIME', 2,
     'Hà Nội', 'Số 1 Trần Hữu Dực, Nam Từ Liêm', 'ONSITE', 14000000, 23000000,
     'Phát triển ứng dụng di động Smart City cho người dân trên React Native và TypeScript.',
     'Kinh nghiệm JavaScript/TypeScript, React hoặc React Native, REST API.',
     'Lương thưởng cạnh tranh, phụ cấp ăn trưa & gửi xe.',
     DATE '2027-03-31', 'APPROVED', NULL, '43bfec68-1546-4b8d-a501-c18fe69a01e5', '43bfec68-1546-4b8d-a501-c18fe69a01e5',
     'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-12-09 14:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-07 09:00:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000008', '55555555-5555-4555-8555-555555555555',
     'Java Backend Developer (Middle)', 'Java Backend Developer', 'MIDDLE', 'FULLTIME', 2,
     'TP. Hồ Chí Minh', 'Z06 Đường số 13, Quận 7', 'HYBRID', 25000000, 42000000,
     'Thiết kế và tối ưu dịch vụ thanh toán Fintech tải cao với Java 17, Spring Boot, Redis và Kafka.',
     'Thành thạo Java Core, Spring Boot, SQL, Docker, Redis/Microservices.',
     'ESOP, thưởng hiệu suất quý, gói khám sức khỏe gia đình.',
     DATE '2027-03-31', 'APPROVED', NULL, 'f015c129-aa6a-44f5-a2b3-d40e8bf0645f', 'f015c129-aa6a-44f5-a2b3-d40e8bf0645f',
     'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-12-10 09:30:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-08 09:00:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000009', '22222222-2222-4222-8222-222222222222',
     'Thực tập sinh Backend Spring Boot', 'Backend Intern', 'INTERN', 'INTERNSHIP', 4,
     'Đà Nẵng', '16 Lý Thường Kiệt, Hải Châu', 'ONSITE', 3000000, 5000000,
     'Thực tập trực tiếp trên dự án API nội bộ với sự kèm cặp của Mentor Senior, cơ hội lên nhân viên chính thức.',
     'Có kiến thức nền tảng Java Core, SQL và Git.',
     'Hỗ trợ ăn trưa, chứng nhận thực tập và xét duyệt chuyển chính thức.',
     DATE '2027-03-15', 'APPROVED', NULL, '3a69019f-9dbf-468e-be8c-d59b845ca555', '3a69019f-9dbf-468e-be8c-d59b845ca555',
     'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-12-11 09:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, 'IOC-2027-B1', 12, 0,
     TIMESTAMPTZ '2026-12-09 09:00:00+07', NOW()),

    -- PRIVATE IOC (3 JD)
    ('d0000000-0000-4000-8000-000000000091', '11111111-1111-4111-8111-111111111111',
     'Thực tập IOC B1 — Java Banking Gateway', 'Java Backend Intern', 'INTERN', 'INTERNSHIP', 5,
     'Hà Nội', 'Tầng 21, Tòa nhà Handico, Nam Từ Liêm', 'ONSITE', 3500000, 5500000,
     'Lịch sử đợt thực tập IOC Mùa Thu 2026 (đã hoàn thành nghiệm thu và đóng đợt).',
     'Hoàn thành chương trình đào tạo nền tảng Rikkei Academy.',
     'Chứng nhận thực tập và đồng bộ điểm PM về Skill Profile.',
     DATE '2026-12-07', 'CLOSED', NULL, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25',
     'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-09-12 09:00:00+07', 'PRIVATE',
     '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'Phạm Minh Đức',
     'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', 'IOC-2026-B1', 12, 0,
     TIMESTAMPTZ '2026-09-12 09:00:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000092', '11111111-1111-4111-8111-111111111111',
     'Thực tập IOC B2 — Backend / Fullstack', 'Fullstack Intern', 'INTERN', 'INTERNSHIP', 5,
     'Hà Nội', 'Tầng 21, Tòa nhà Handico, Nam Từ Liêm', 'HYBRID', 4000000, 6000000,
     'JD nội bộ dành riêng cho đợt thực tập IOC Mùa Đông 2026 (IOC-2026-B2), phát triển module quản lý ứng tuyển.',
     'Đã được Staff & Mentor phê duyệt ghi danh vào đợt IOC-2026-B2.',
     'Mentoring trực tiếp 1-1, đánh giá năng lực xác thực & cơ hội nhận Offer chính thức.',
     DATE '2027-03-08', 'APPROVED', NULL, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25',
     'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-12-12 09:30:00+07', 'PRIVATE',
     '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'Phạm Minh Đức',
     'IOC-2026-B2', 'Đợt thực tập IOC Mùa Đông 2026', 'IOC-2026-B2', 12, 0,
     TIMESTAMPTZ '2026-12-12 09:30:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000093', '22222222-2222-4222-8222-222222222222',
     'Thực tập IOC B1 — Frontend Analytics', 'Frontend Intern', 'INTERN', 'INTERNSHIP', 4,
     'Đà Nẵng', '16 Lý Thường Kiệt, Hải Châu', 'HYBRID', 3500000, 5500000,
     'JD nội bộ IOC-2026-B1 của Rikkei Digital Solutions (đã hoàn thành nghiệm thu và đóng đợt).',
     'Ghi danh nội bộ bởi Staff/Mentor phụ trách đợt IOC-2026-B1.',
     'Đánh giá năng lực theo kỹ năng JD & cơ hội chuyển đổi nhân viên.',
     DATE '2026-12-07', 'CLOSED', NULL, '3a69019f-9dbf-468e-be8c-d59b845ca555', '3a69019f-9dbf-468e-be8c-d59b845ca555',
     'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-09-13 09:30:00+07', 'PRIVATE',
     '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'mentor2@rikkeijobs.test', 'Vũ Hoàng Nam',
     'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', 'IOC-2026-B1', 12, 0,
     TIMESTAMPTZ '2026-09-13 09:30:00+07', NOW()),

    -- PENDING (2 JD chờ Staff duyệt live)
    ('d0000000-0000-4000-8000-000000000011', '11111111-1111-4111-8111-111111111111',
     'Backend Cloud Native Developer', 'Cloud Backend Developer', 'JUNIOR', 'FULLTIME', 2,
     'Hà Nội', 'Tầng 21, Tòa nhà Handico, Nam Từ Liêm', 'HYBRID', 18000000, 30000000,
     'Phát triển dịch vụ cloud-native trên Kubernetes, Spring Boot và OpenTelemetry.',
     'Có kiến thức Docker, Kubernetes, Java Spring Boot.',
     'Lương thưởng hấp dẫn, hỗ trợ thi CKA.',
     DATE '2027-03-31', 'PENDING', NULL, 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25',
     NULL, NULL, 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-29 10:00:00+07', NOW()),

    ('d0000000-0000-4000-8000-000000000012', '33333333-3333-4333-8333-333333333333',
     'AI Engineer Junior (LLM & RAG)', 'AI Engineer', 'JUNIOR', 'FULLTIME', 2,
     'Hà Nội', '17 Duy Tân, Cầu Giấy', 'ONSITE', 20000000, 35000000,
     'Tích hợp mô hình LLM, kiểm soát PII masking và xây dựng RAG pipeline cho sản phẩm doanh nghiệp.',
     'Nắm vững Python, Machine Learning cơ bản, REST API.',
     'Môi trường nghiên cứu AI chuyên sâu.',
     DATE '2027-03-31', 'PENDING', NULL, '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee', '1f176cc2-057b-4cc0-ab0e-f35a31fd3bee',
     NULL, NULL, 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-30 09:00:00+07', NOW()),

    -- DRAFT (1 JD riêng của ducanhn2810@gmail.com)
    ('d0000000-0000-4000-8000-000000000013', '11111111-1111-4111-8111-111111111111',
     'Technical Lead Java Microservices (Bản nháp)', 'Tech Lead', 'SENIOR', 'FULLTIME', 1,
     'Hà Nội', 'Tầng 21, Tòa nhà Handico, Nam Từ Liêm', 'HYBRID', 40000000, 60000000,
     'Bản nháp đang chờ HR hoàn thiện mô tả trước khi gửi duyệt.',
     '5+ năm kinh nghiệm kiến trúc Microservices Java.',
     'Gói phúc lợi cấp quản lý.',
     DATE '2027-03-31', 'DRAFT', NULL, '5326dd94-3eef-481a-ab1c-1067d9697875', '5326dd94-3eef-481a-ab1c-1067d9697875',
     NULL, NULL, 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-30 14:00:00+07', NOW()),

    -- REJECTED (1 JD bị từ chối kèm lý do)
    ('d0000000-0000-4000-8000-000000000014', '44444444-4444-4444-8444-444444444444',
     'Thực tập System Admin', 'System Admin', 'INTERN', 'PARTTIME', 2,
     'Hà Nội', 'Số 1 Trần Hữu Dực, Nam Từ Liêm', 'ONSITE', 2000000, 3000000,
     'Quản trị máy chủ Linux nội bộ.',
     'Biết Linux cơ bản.',
     'Hỗ trợ ăn trưa.',
     DATE '2027-02-28', 'REJECTED', 'Mô tả yêu cầu kỹ năng và quyền lợi còn sơ sài, đề nghị bổ sung lộ trình đào tạo cụ thể.',
     '43bfec68-1546-4b8d-a501-c18fe69a01e5', '43bfec68-1546-4b8d-a501-c18fe69a01e5',
     'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-12-18 11:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-12-16 09:00:00+07', NOW()),

    -- CLOSED (1 JD của công ty 6 đang bị khóa)
    ('d0000000-0000-4000-8000-000000000015', '66666666-6666-4666-8666-666666666666',
     'Frontend Vue.js Developer', 'Frontend Developer', 'JUNIOR', 'FULLTIME', 2,
     'Hà Nội', 'CMC Tower, 11 Duy Tân, Cầu Giấy', 'ONSITE', 13000000, 20000000,
     'Tin tuyển dụng đã bị đóng tự động do doanh nghiệp đang bị tạm khóa.',
     'Thành thạo Vue.js và JavaScript.',
     'Thưởng tháng 13.',
     DATE '2026-12-20', 'CLOSED', NULL, 'staff2@rikkeijobs.test', NULL,
     'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-11-10 09:00:00+07', 'PUBLIC', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0,
     TIMESTAMPTZ '2026-11-05 09:00:00+07', NOW())
ON CONFLICT (id) DO NOTHING;

-- job_skills (dùng UUID skill chuẩn trong assessment_db, JAVA_CORE canonical)
INSERT INTO job_skills (job_id, skill_id, skill_code, skill_name, required, min_score) VALUES
    -- j-pub-01 Java Backend Fresher
    ('d0000000-0000-4000-8000-000000000001', '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000001', '5f08e751-8417-4de1-92e4-1c71ddb955be', 'SPRING_BOOT', 'Spring Boot', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000001', '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000001', 'e1a2b233-859a-4ea6-b4ee-8ce447b48fe4', 'DOCKER', 'Docker', FALSE, 70),
    ('d0000000-0000-4000-8000-000000000001', 'bd71d844-3033-4e68-8662-218cbe216c2a', 'GIT', 'Git', FALSE, 60),
    -- j-pub-02 React Frontend
    ('d0000000-0000-4000-8000-000000000002', 'b8a08824-c524-453e-8aad-188c5336ee75', 'REACT', 'React', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000002', '5382647b-987f-4854-9d9b-9a847facadfa', 'TYPESCRIPT', 'TypeScript', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000002', 'a4f464d6-e44a-4eb1-9a92-08b8ab926089', 'JAVASCRIPT', 'JavaScript', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000002', '52ccab3c-2785-4425-bcfc-de94977263a5', 'HTML_CSS', 'HTML/CSS', FALSE, 70),
    -- j-pub-03 Fullstack (owner: ducanhn2810)
    ('d0000000-0000-4000-8000-000000000003', '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000003', '5f08e751-8417-4de1-92e4-1c71ddb955be', 'SPRING_BOOT', 'Spring Boot', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000003', 'b8a08824-c524-453e-8aad-188c5336ee75', 'REACT', 'React', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000003', '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', FALSE, 65),
    -- j-pub-04 DevOps Junior
    ('d0000000-0000-4000-8000-000000000004', 'e1a2b233-859a-4ea6-b4ee-8ce447b48fe4', 'DOCKER', 'Docker', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000004', 'd6a9e8f0-7e5c-4b0b-8d43-99e680851f81', 'CI_CD', 'CI/CD', TRUE, 65),
    ('d0000000-0000-4000-8000-000000000004', '9c75de01-3a6b-4a55-9a48-f710051939dd', 'LINUX_BASH', 'Linux & Bash', FALSE, 65),
    -- j-pub-05 QA Automation
    ('d0000000-0000-4000-8000-000000000005', '6ae34aaa-853c-43e1-bcbb-fb46b3c6b874', 'TESTING', 'Testing', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000005', '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', TRUE, 60),
    ('d0000000-0000-4000-8000-000000000005', 'bd71d844-3033-4e68-8662-218cbe216c2a', 'GIT', 'Git', FALSE, 55),
    -- j-pub-06 Data Engineer
    ('d0000000-0000-4000-8000-000000000006', '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000006', '2c8db8ac-461e-477b-a604-d38258564034', 'PYTHON', 'Python', TRUE, 70),
    -- j-pub-07 Mobile React Native
    ('d0000000-0000-4000-8000-000000000007', '397193cf-1249-4764-91c5-10ec526fdd4b', 'REACT_NATIVE', 'React Native', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000007', '5382647b-987f-4854-9d9b-9a847facadfa', 'TYPESCRIPT', 'TypeScript', TRUE, 65),
    ('d0000000-0000-4000-8000-000000000007', 'b8a08824-c524-453e-8aad-188c5336ee75', 'REACT', 'React', FALSE, 65),
    -- j-pub-08 Java Mid
    ('d0000000-0000-4000-8000-000000000008', '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', TRUE, 85),
    ('d0000000-0000-4000-8000-000000000008', '5f08e751-8417-4de1-92e4-1c71ddb955be', 'SPRING_BOOT', 'Spring Boot', TRUE, 80),
    ('d0000000-0000-4000-8000-000000000008', '6b011908-e64a-4afc-bb12-cb2d84f30005', 'MICROSERVICES', 'Microservices', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000008', '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', FALSE, 75),
    -- j-pub-09 Intern Spring Boot
    ('d0000000-0000-4000-8000-000000000009', '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', TRUE, 60),
    ('d0000000-0000-4000-8000-000000000009', '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', TRUE, 55),
    ('d0000000-0000-4000-8000-000000000009', 'bd71d844-3033-4e68-8662-218cbe216c2a', 'GIT', 'Git', FALSE, 50),
    -- j-priv-01 IOC B1 Java Banking Gateway (mentor1)
    ('d0000000-0000-4000-8000-000000000091', '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000091', '5f08e751-8417-4de1-92e4-1c71ddb955be', 'SPRING_BOOT', 'Spring Boot', TRUE, 65),
    ('d0000000-0000-4000-8000-000000000091', '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', TRUE, 65),
    -- j-priv-02 IOC B2 Backend/Fullstack (mentor1)
    ('d0000000-0000-4000-8000-000000000092', '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000092', '5f08e751-8417-4de1-92e4-1c71ddb955be', 'SPRING_BOOT', 'Spring Boot', TRUE, 65),
    ('d0000000-0000-4000-8000-000000000092', 'b8a08824-c524-453e-8aad-188c5336ee75', 'REACT', 'React', TRUE, 65),
    ('d0000000-0000-4000-8000-000000000092', 'bd71d844-3033-4e68-8662-218cbe216c2a', 'GIT', 'Git', FALSE, 60),
    -- j-priv-03 IOC B1 Frontend Analytics (mentor2)
    ('d0000000-0000-4000-8000-000000000093', 'b8a08824-c524-453e-8aad-188c5336ee75', 'REACT', 'React', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000093', '5382647b-987f-4854-9d9b-9a847facadfa', 'TYPESCRIPT', 'TypeScript', TRUE, 65),
    ('d0000000-0000-4000-8000-000000000093', 'a4089ef1-e864-42d1-a9f3-6d82bbda1aca', 'TEAMWORK', 'Teamwork', FALSE, 65),
    -- j-pending-01, 02, j-draft-01, j-rejected-01, j-closed-01
    ('d0000000-0000-4000-8000-000000000011', '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000011', '5cf70de7-aeb5-483b-a1e6-c69bb9f79d43', 'KUBERNETES', 'Kubernetes', TRUE, 65),
    ('d0000000-0000-4000-8000-000000000012', '2c8db8ac-461e-477b-a604-d38258564034', 'PYTHON', 'Python', TRUE, 75),
    ('d0000000-0000-4000-8000-000000000012', 'b3cdb9e7-7c0f-4a17-9430-f57d89194438', 'MACHINE_LEARNING', 'Machine Learning', TRUE, 70),
    ('d0000000-0000-4000-8000-000000000013', '6b011908-e64a-4afc-bb12-cb2d84f30005', 'MICROSERVICES', 'Microservices', TRUE, 85),
    ('d0000000-0000-4000-8000-000000000014', '9c75de01-3a6b-4a55-9a48-f710051939dd', 'LINUX_BASH', 'Linux & Bash', TRUE, 60),
    ('d0000000-0000-4000-8000-000000000015', '5399b7fe-adb0-4e9a-847a-39554aa8c0da', 'VUEJS', 'Vue.js', TRUE, 70)
ON CONFLICT (job_id, skill_id) DO NOTHING;

-- 4 internal_internship_proposals (đủ ACCEPTED, IN_DISCUSSION, PENDING, REJECTED)
INSERT INTO internal_internship_proposals (
    id, mentor_id, mentor_email, mentor_name, company_id, target_hr_id, target_hr_email, target_hr_name,
    title, position, ioc_batch_id, ioc_batch_name, group_name, topic_name,
    duration_weeks, start_date, end_date, message, hr_note, status, created_job_id,
    reviewed_by, reviewed_at, created_by_role, created_by_user_id, created_by_name,
    hr_modified, awaiting_party, last_updated_by_role, revision_count, version, created_at, updated_at
) VALUES
    ('a1b2c3d4-0000-4000-8000-000000000001', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'Phạm Minh Đức',
     '11111111-1111-4111-8111-111111111111', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'hr1@rikkeijobs.test', 'HR Account One',
     'Thực tập IOC B2 — Backend / Fullstack', 'Fullstack Intern', 'IOC-2026-B2', 'Đợt thực tập IOC Mùa Đông 2026',
     'Nhóm 03 - IOC B2 Fullstack', 'Phát triển module quản lý ứng tuyển IOC B2',
     12, DATE '2026-12-15', DATE '2027-03-08', 'Đề xuất mở JD Private IOC-2026-B2 cho nhóm Fullstack.',
     'Đã chấp nhận và khởi tạo Private JD gắn đợt IOC-2026-B2.', 'ACCEPTED', 'd0000000-0000-4000-8000-000000000092',
     'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', TIMESTAMPTZ '2026-12-12 09:30:00+07', 'MENTOR', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'Phạm Minh Đức',
     FALSE, NULL, 'HR', 1, 0, TIMESTAMPTZ '2026-12-10 08:00:00+07', TIMESTAMPTZ '2026-12-12 09:30:00+07'),

    ('a1b2c3d4-0000-4000-8000-000000000002', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'Phạm Minh Đức',
     '11111111-1111-4111-8111-111111111111', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'hr1@rikkeijobs.test', 'HR Account One',
     'Thực tập sinh Cloud Native — IOC Xuân 2027', 'DevOps Intern', 'IOC-2027-B1', 'Đợt thực tập IOC Mùa Xuân 2027',
     'Nhóm 01 - Cloud Native CI/CD', 'Triển khai CI/CD và giám sát Grafana/Loki',
     12, DATE '2027-01-15', DATE '2027-04-15', 'Đề xuất đợt thực tập mùa Xuân 2027 cho định hướng Cloud/DevOps.',
     'Đang trao đổi điều chỉnh chỉ tiêu Docker tối thiểu.', 'IN_DISCUSSION', NULL,
     NULL, NULL, 'STAFF', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'Hoàng Thu Hà',
     TRUE, 'STAFF', 'HR', 2, 0, TIMESTAMPTZ '2026-12-20 08:00:00+07', TIMESTAMPTZ '2026-12-24 14:00:00+07'),

    ('a1b2c3d4-0000-4000-8000-000000000003', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'mentor2@rikkeijobs.test', 'Vũ Hoàng Nam',
     '22222222-2222-4222-8222-222222222222', '3a69019f-9dbf-468e-be8c-d59b845ca555', 'hr2@rikkeijobs.test', 'HR Account Two',
     'Thực tập sinh Data Pipeline — IOC Xuân 2027', 'Data Engineer Intern', 'IOC-2027-B1', 'Đợt thực tập IOC Mùa Xuân 2027',
     'Nhóm 02 - Data Analytics', 'Xây dựng ETL pipeline PostgreSQL & dashboard',
     12, DATE '2027-01-15', DATE '2027-04-15', 'Đề xuất hợp tác mở lớp thực tập dữ liệu IOC Xuân 2027.',
     NULL, 'PENDING', NULL,
     NULL, NULL, 'STAFF', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'Hoàng Thu Hà',
     FALSE, 'HR', 'STAFF', 0, 0, TIMESTAMPTZ '2026-12-28 09:00:00+07', TIMESTAMPTZ '2026-12-28 09:00:00+07'),

    ('a1b2c3d4-0000-4000-8000-000000000004', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'mentor2@rikkeijobs.test', 'Vũ Hoàng Nam',
     '44444444-4444-4444-8444-444444444444', '43bfec68-1546-4b8d-a501-c18fe69a01e5', 'hr4@rikkeijobs.test', 'HR Account Four',
     'Thực tập sinh Security Ops — IOC B2', 'SecOps Intern', 'IOC-2026-B2', 'Đợt thực tập IOC Mùa Đông 2026',
     'Nhóm 04 - SecOps', 'Giám sát bảo mật mạng nội bộ',
     12, DATE '2026-12-15', DATE '2027-03-08', 'Đề xuất mở nhóm thực tập SecOps.',
     'Chưa có định biên tiếp nhận thực tập sinh SecOps trong quý này.', 'REJECTED', NULL,
     '43bfec68-1546-4b8d-a501-c18fe69a01e5', TIMESTAMPTZ '2026-12-14 16:00:00+07', 'MENTOR', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'Vũ Hoàng Nam',
     FALSE, NULL, 'HR', 1, 0, TIMESTAMPTZ '2026-12-11 09:00:00+07', TIMESTAMPTZ '2026-12-14 16:00:00+07')
ON CONFLICT (id) DO NOTHING;

INSERT INTO internal_internship_proposal_candidates (id, proposal_id, user_id, candidate_email, candidate_name, note) VALUES
    ('a1b2c3d5-0000-4000-8000-000000000001', 'a1b2c3d4-0000-4000-8000-000000000001', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'candidate6@rikkeijobs.test', 'Đỗ Thị Hương', 'Thành viên IOC B2'),
    ('a1b2c3d5-0000-4000-8000-000000000002', 'a1b2c3d4-0000-4000-8000-000000000002', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'candidate1@rikkeijobs.test', 'Nguyễn Văn An', 'Đã hoàn thành tốt IOC B1'),
    ('a1b2c3d5-0000-4000-8000-000000000003', 'a1b2c3d4-0000-4000-8000-000000000002', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'candidate4@rikkeijobs.test', 'Phạm Thu Dung', 'Cần rèn thêm Docker'),
    ('a1b2c3d5-0000-4000-8000-000000000004', 'a1b2c3d4-0000-4000-8000-000000000003', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'candidate9@rikkeijobs.test', 'Đặng Quốc Khánh', 'Nền tảng Java/SQL tốt'),
    ('a1b2c3d5-0000-4000-8000-000000000005', 'a1b2c3d4-0000-4000-8000-000000000003', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'candidate7@rikkeijobs.test', 'Hoàng Văn Hải', 'Chờ duyệt hồ sơ công khai'),
    ('a1b2c3d5-0000-4000-8000-000000000006', 'a1b2c3d4-0000-4000-8000-000000000004', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'candidate8@rikkeijobs.test', 'Bùi Thị Khánh', 'Đề xuất cũ đã từ chối')
ON CONFLICT (proposal_id, user_id) DO NOTHING;

INSERT INTO internal_internship_proposal_messages (id, proposal_id, sender_id, sender_role, sender_name, content, created_at) VALUES
    ('a1b2c3d6-0000-4000-8000-000000000001', 'a1b2c3d4-0000-4000-8000-000000000001', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'MENTOR', 'Phạm Minh Đức', 'Nhờ HR duyệt JD Private IOC B2 cho nhóm Fullstack.', TIMESTAMPTZ '2026-12-10 08:00:00+07'),
    ('a1b2c3d6-0000-4000-8000-000000000002', 'a1b2c3d4-0000-4000-8000-000000000001', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'HR Account One', 'Đã xác nhận và mở Private JD IOC B2.', TIMESTAMPTZ '2026-12-12 09:30:00+07'),
    ('a1b2c3d6-0000-4000-8000-000000000003', 'a1b2c3d4-0000-4000-8000-000000000002', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'Hoàng Thu Hà', 'Gửi HR Rikkeisoft xem xét đề xuất IOC Xuân 2027.', TIMESTAMPTZ '2026-12-20 08:00:00+07'),
    ('a1b2c3d6-0000-4000-8000-000000000004', 'a1b2c3d4-0000-4000-8000-000000000002', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'HR Account One', 'Đề nghị tăng yêu cầu Docker tối thiểu lên 60 điểm.', TIMESTAMPTZ '2026-12-22 10:15:00+07'),
    ('a1b2c3d6-0000-4000-8000-000000000005', 'a1b2c3d4-0000-4000-8000-000000000002', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'Hoàng Thu Hà', 'Đã ghi nhận, chờ thống nhất khung đánh giá và gửi lại HR.', TIMESTAMPTZ '2026-12-24 14:00:00+07'),
    ('a1b2c3d6-0000-4000-8000-000000000006', 'a1b2c3d4-0000-4000-8000-000000000003', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'Hoàng Thu Hà', 'Kính gửi HR Rikkei Digital xem xét đề xuất nhóm Data Xuân 2027.', TIMESTAMPTZ '2026-12-28 09:00:00+07'),
    ('a1b2c3d6-0000-4000-8000-000000000007', 'a1b2c3d4-0000-4000-8000-000000000004', '43bfec68-1546-4b8d-a501-c18fe69a01e5', 'HR', 'HR Account Four', 'Cảm ơn Mentor, quý này đơn vị tạm ngưng tuyển thực tập SecOps.', TIMESTAMPTZ '2026-12-14 16:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 8 job_enrolled_candidates (khớp 1-1 internship_placements & intern_complaints; V26 CHECK: ACTIVE/COMPLETED/CLOSED/REMOVED)
INSERT INTO job_enrolled_candidates (
    id, job_id, user_id, candidate_email, candidate_name, batch_id, status,
    enrolled_by, enrolled_at, removed_at, removal_reason, source_complaint_id
) VALUES
    ('e2000001-0000-4000-8000-000000000001', 'd0000000-0000-4000-8000-000000000092', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'candidate6@rikkeijobs.test', 'Đỗ Thị Hương', 'IOC-2026-B2', 'ACTIVE', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-15 08:30:00+07', NULL, NULL, NULL),
    ('e2000001-0000-4000-8000-000000000002', 'd0000000-0000-4000-8000-000000000091', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'candidate1@rikkeijobs.test', 'Nguyễn Văn An', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, NULL),
    ('e2000001-0000-4000-8000-000000000003', 'd0000000-0000-4000-8000-000000000091', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'candidate3@rikkeijobs.test', 'Lê Hoàng Cường', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, NULL),
    ('e2000001-0000-4000-8000-000000000004', 'd0000000-0000-4000-8000-000000000091', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'candidate4@rikkeijobs.test', 'Phạm Thu Dung', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, NULL),
    ('e2000001-0000-4000-8000-000000000005', 'd0000000-0000-4000-8000-000000000093', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'candidate5@rikkeijobs.test', 'Vũ Đức Giang', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, NULL),
    ('e2000001-0000-4000-8000-000000000006', 'd0000000-0000-4000-8000-000000000092', '797c5663-386b-4e96-9112-6d3e414b4449', 'candidate2@rikkeijobs.test', 'Trần Thị Bình', 'IOC-2026-B2', 'REMOVED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-15 09:00:00+07', TIMESTAMPTZ '2026-12-18 10:00:00+07', 'Ứng viên chuyển sang theo quy trình tuyển dụng chính thức Frontend React.', NULL),
    ('e2000001-0000-4000-8000-000000000007', 'd0000000-0000-4000-8000-000000000091', '797c5663-386b-4e96-9112-6d3e414b4449', 'candidate2@rikkeijobs.test', 'Trần Thị Bình', 'IOC-2026-B1', 'COMPLETED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', NULL, NULL, NULL),
    ('e2000001-0000-4000-8000-000000000008', 'd0000000-0000-4000-8000-000000000091', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'candidate10@rikkeijobs.test', 'Ngô Mai Linh', 'IOC-2026-B1', 'REMOVED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-09-15 08:30:00+07', TIMESTAMPTZ '2026-11-28 16:00:00+07', 'Rút khỏi đợt IOC-2026-B1 theo quyết định xử lý khiếu nại vi phạm quy chế.', '99000003-0000-4000-8000-000000000004')
ON CONFLICT (job_id, user_id) DO NOTHING;

-- 4 job_shortlists
INSERT INTO job_shortlists (job_id, user_id, created_at) VALUES
    ('d0000000-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', TIMESTAMPTZ '2026-12-20 09:00:00+07'),
    ('d0000000-0000-4000-8000-000000000001', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', TIMESTAMPTZ '2026-12-20 09:30:00+07'),
    ('d0000000-0000-4000-8000-000000000003', '6f7d791c-8ef0-4404-ab53-5871eb562621', TIMESTAMPTZ '2026-12-22 10:00:00+07'),
    ('d0000000-0000-4000-8000-000000000009', 'f848319f-9e6e-4815-a697-2fe2400fd32f', TIMESTAMPTZ '2026-12-23 11:00:00+07')
ON CONFLICT (job_id, user_id) DO NOTHING;

-- 3 job_invitations (status: PENDING | APPLIED | DECLINED — APPLIED khớp đúng đơn r-06 của candidate4 -> j-pub-04)
INSERT INTO job_invitations (id, job_id, company_id, candidate_user_id, status, message, created_at, updated_at) VALUES
    ('e3000001-0000-4000-8000-000000000001', 'd0000000-0000-4000-8000-000000000001', '11111111-1111-4111-8111-111111111111', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'PENDING', 'Rikkeisoft mời bạn xem xét vị trí Java Backend Fresher sau khi hoàn thành bổ sung kỹ năng.', TIMESTAMPTZ '2026-12-27 09:00:00+07', NOW()),
    ('e3000001-0000-4000-8000-000000000002', 'd0000000-0000-4000-8000-000000000004', '22222222-2222-4222-8222-222222222222', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'APPLIED', 'Rikkei Digital Solutions mời bạn ứng tuyển vị trí DevOps Junior song song lộ trình học Docker.', TIMESTAMPTZ '2026-12-26 10:00:00+07', TIMESTAMPTZ '2026-12-29 15:00:00+07'),
    ('e3000001-0000-4000-8000-000000000003', 'd0000000-0000-4000-8000-000000000005', '33333333-3333-4333-8333-333333333333', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'DECLINED', 'FPT Software mời bạn phỏng vấn vị trí QA Automation.', TIMESTAMPTZ '2026-12-19 14:00:00+07', TIMESTAMPTZ '2026-12-20 09:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 6 saved_jobs
INSERT INTO saved_jobs (id, user_id, job_id, saved_at) VALUES
    ('e4000001-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'd0000000-0000-4000-8000-000000000003', TIMESTAMPTZ '2026-12-25 10:00:00+07'),
    ('e4000001-0000-4000-8000-000000000002', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'd0000000-0000-4000-8000-000000000008', TIMESTAMPTZ '2026-12-26 11:00:00+07'),
    ('e4000001-0000-4000-8000-000000000003', '797c5663-386b-4e96-9112-6d3e414b4449', 'd0000000-0000-4000-8000-000000000003', TIMESTAMPTZ '2026-12-24 15:00:00+07'),
    ('e4000001-0000-4000-8000-000000000004', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'd0000000-0000-4000-8000-000000000008', TIMESTAMPTZ '2026-12-27 09:00:00+07'),
    ('e4000001-0000-4000-8000-000000000005', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'd0000000-0000-4000-8000-000000000001', TIMESTAMPTZ '2026-12-27 16:30:00+07'),
    ('e4000001-0000-4000-8000-000000000006', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'd0000000-0000-4000-8000-000000000009', TIMESTAMPTZ '2026-12-28 08:45:00+07')
ON CONFLICT (id) DO NOTHING;

-- 45 job_views (2026-12-18..2026-12-30)
INSERT INTO job_views (id, job_id, user_id, viewed_at)
SELECT
    ('e5000001-0000-4000-8000-' || lpad(gs::text, 12, '0'))::uuid,
    ('d0000000-0000-4000-8000-' || lpad(((gs - 1) % 9 + 1)::text, 12, '0'))::uuid,
    CASE (gs % 6)
        WHEN 0 THEN 'ed854c07-f3eb-48f1-a186-4e7135f54645'::uuid
        WHEN 1 THEN '797c5663-386b-4e96-9112-6d3e414b4449'::uuid
        WHEN 2 THEN '4a09b051-d7ab-40a5-8322-963ec9ebdbd7'::uuid
        WHEN 3 THEN 'f848319f-9e6e-4815-a697-2fe2400fd32f'::uuid
        WHEN 4 THEN '6257a31f-e618-4ec1-ad25-67574b41a04e'::uuid
        ELSE 'c633fa6f-51e7-4257-a13b-9bc051acab55'::uuid
    END,
    TIMESTAMPTZ '2026-12-18 08:00:00+07' + make_interval(days => (gs - 1) % 13, hours => gs % 10, mins => (gs * 7) % 55)
FROM generate_series(1, 45) AS gs
ON CONFLICT (id) DO NOTHING;

-- 4 company_actions (CHECK: LOCK | UNLOCK | APPROVE_JD | REJECT_JD)
INSERT INTO company_actions (id, company_id, action, target_id, reason, staff_id, created_at) VALUES
    ('e6000001-0000-4000-8000-000000000001', '66666666-6666-4666-8666-666666666666', 'LOCK', '66666666-6666-4666-8666-666666666666', 'Tạm khóa do phát sinh báo cáo vi phạm chưa giải trình đầy đủ.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-19 10:00:00+07'),
    ('e6000001-0000-4000-8000-000000000002', '11111111-1111-4111-8111-111111111111', 'APPROVE_JD', 'd0000000-0000-4000-8000-000000000001', 'Nội dung JD đầy đủ, mức lương minh bạch, khớp khung kỹ năng.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-01 09:00:00+07'),
    ('e6000001-0000-4000-8000-000000000003', '11111111-1111-4111-8111-111111111111', 'APPROVE_JD', 'd0000000-0000-4000-8000-000000000003', 'Duyệt JD Fullstack thuộc HR Lê Tuyển Dụng phụ trách.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-05 10:00:00+07'),
    ('e6000001-0000-4000-8000-000000000004', '44444444-4444-4444-8444-444444444444', 'REJECT_JD', 'd0000000-0000-4000-8000-000000000014', 'Mô tả yêu cầu kỹ năng và quyền lợi còn sơ sài.', '11543763-075b-4fac-a197-c106523d1b1a', TIMESTAMPTZ '2026-12-18 11:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 1 complaint_execution_logs & 1 intern_disciplinary_restrictions (gắn khiếu nại EXECUTED của candidate10 ở evidence_db)
INSERT INTO complaint_execution_logs (
    complaint_id, job_id, action_type, violation_type, violating_user_id, replacement_user_id,
    sync_status, sync_warnings, executed_by, executed_at, version
) VALUES (
    '99000003-0000-4000-8000-000000000004',
    'd0000000-0000-4000-8000-000000000091',
    'REMOVE_ONLY',
    'POLICY_VIOLATION',
    '1c1cae0c-2691-4876-a05e-e1c133a1f013',
    NULL,
    'SUCCESS',
    NULL,
    'febb9201-6c38-4ee4-a293-4144ef2c6142',
    TIMESTAMPTZ '2026-11-28 16:00:00+07',
    0
) ON CONFLICT (complaint_id) DO NOTHING;

INSERT INTO intern_disciplinary_restrictions (
    id, user_id, source_complaint_id, restriction_type, scope_batch_id, reason, active,
    created_by, created_at, lifted_by, lifted_at
) VALUES (
    'e7000001-0000-4000-8000-000000000001',
    '1c1cae0c-2691-4876-a05e-e1c133a1f013',
    '99000003-0000-4000-8000-000000000004',
    'BATCH_SUSPENDED',
    'IOC-2026-B1',
    'Tạm dừng tham gia đợt IOC-2026-B1 do vắng mặt không phép nhiều buổi (đã kết thúc đợt và gỡ hạn chế).',
    FALSE,
    'febb9201-6c38-4ee4-a293-4144ef2c6142',
    TIMESTAMPTZ '2026-11-28 16:00:00+07',
    '7f07e166-c18f-41c0-9e4c-083c62812272',
    TIMESTAMPTZ '2026-12-08 09:00:00+07'
) ON CONFLICT (source_complaint_id) DO NOTHING;
