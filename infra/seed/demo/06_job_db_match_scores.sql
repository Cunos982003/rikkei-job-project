-- =============================================================================
-- DEMO SEED 06: job_db — match_scores (đồng bộ với skill_scores ở assessment_db)
-- Data-only. stale = FALSE để hiển thị ngay khi HR/Candidate xem.
-- =============================================================================

INSERT INTO match_scores (job_id, user_id, score, below_minimum, detail, stale, computed_at) VALUES
    -- j-pub-01 Java Backend Fresher
    ('d0000000-0000-4000-8000-000000000001', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 92.5, FALSE, 'Đạt toàn bộ kỹ năng bắt buộc (Java Core, Spring Boot, SQL).', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000001', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 96.0, FALSE, 'Vượt chuẩn toàn bộ kỹ năng bắt buộc và Docker ưu tiên.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000001', '6f7d791c-8ef0-4404-ab53-5871eb562621', 84.5, FALSE, 'Đạt toàn bộ kỹ năng bắt buộc.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000001', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 74.0, TRUE, 'Cần bổ sung SQL đạt tối thiểu 70.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000001', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 54.0, TRUE, 'Thiếu ngưỡng bắt buộc: Spring Boot (52/75), SQL (55/70), Java Core (65/75).', FALSE, NOW()),
    -- j-pub-02 React Frontend
    ('d0000000-0000-4000-8000-000000000002', '797c5663-386b-4e96-9112-6d3e414b4449', 91.0, FALSE, 'Đạt xuất sắc React, TypeScript, JavaScript, HTML/CSS.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000002', '6257a31f-e618-4ec1-ad25-67574b41a04e', 93.5, FALSE, 'Ứng viên phù hợp nhất — đã nhận việc.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000002', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 76.0, TRUE, 'Mạnh React, thiếu bằng chứng TypeScript xác thực.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000002', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 70.5, TRUE, 'Cần bổ sung TypeScript & JavaScript.', FALSE, NOW()),
    -- j-pub-03 Fullstack (owner: ducanhn2810)
    ('d0000000-0000-4000-8000-000000000003', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 94.0, FALSE, 'Đạt xuất sắc cả Backend & Frontend.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000003', '6f7d791c-8ef0-4404-ab53-5871eb562621', 80.5, TRUE, 'Mạnh Java/Spring/SQL, thiếu bằng chứng React.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000003', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 82.0, TRUE, 'Mạnh Java/Spring/SQL, chưa xác thực React.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000003', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 81.5, FALSE, 'Cân bằng tốt cả Java/Spring/React.', FALSE, NOW()),
    -- j-pub-04 DevOps Junior
    ('d0000000-0000-4000-8000-000000000004', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 78.0, TRUE, 'Đạt Docker (80/70), cần bổ sung CI/CD.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000004', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 65.0, TRUE, 'Docker mới ở mức tự khai, thiếu CI/CD.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000004', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 42.0, TRUE, 'Thiếu kỹ năng bắt buộc Docker (38/70) và CI/CD.', FALSE, NOW()),
    -- j-pub-05 QA Automation
    ('d0000000-0000-4000-8000-000000000005', '7d26abe3-98c9-4af8-a904-e57f81783d54', 86.0, FALSE, 'Đạt Testing (76/70) và SQL (65/60).', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000005', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 68.0, TRUE, 'Có Git tốt, cần bằng chứng Testing.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000005', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 66.0, TRUE, 'Đạt SQL & Git, thiếu bằng chứng Testing.', FALSE, NOW()),
    -- j-pub-06 Data Engineer
    ('d0000000-0000-4000-8000-000000000006', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 70.0, TRUE, 'Đạt SQL (82/75), thiếu Python.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000006', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 73.0, TRUE, 'Đạt SQL (86/75), thiếu Python.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000006', '7d26abe3-98c9-4af8-a904-e57f81783d54', 52.0, TRUE, 'Có nền tảng SQL (65/75), thiếu bằng chứng Python ETL.', FALSE, NOW()),
    -- j-pub-07 Mobile React Native
    ('d0000000-0000-4000-8000-000000000007', '797c5663-386b-4e96-9112-6d3e414b4449', 77.0, TRUE, 'Mạnh React & TypeScript, thiếu React Native.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000007', '6257a31f-e618-4ec1-ad25-67574b41a04e', 79.0, TRUE, 'Mạnh React & TypeScript, thiếu React Native.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000007', '7d26abe3-98c9-4af8-a904-e57f81783d54', 35.0, TRUE, 'Nền tảng QA Automation, chưa có bằng chứng React Native & TypeScript.', FALSE, NOW()),
    -- j-pub-08 Java Mid
    ('d0000000-0000-4000-8000-000000000008', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 88.5, TRUE, 'Vượt chuẩn Java Core (92), Spring Boot (89), SQL (86).', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000008', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 84.0, TRUE, 'Đạt Java Core, Spring Boot, SQL; cần bổ sung Microservices.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000008', '6f7d791c-8ef0-4404-ab53-5871eb562621', 76.0, TRUE, 'Cần nâng thêm Microservices.', FALSE, NOW()),
    -- j-pub-09 Intern Spring Boot
    ('d0000000-0000-4000-8000-000000000009', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 82.0, FALSE, 'Phù hợp thực tập để củng cố nền tảng Java & SQL.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000009', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 89.0, FALSE, 'Đạt Java Core (74/60) và SQL (72/55).', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000009', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 97.0, FALSE, 'Vượt xa mức yêu cầu thực tập.', FALSE, NOW()),
    ('d0000000-0000-4000-8000-000000000009', '6f7d791c-8ef0-4404-ab53-5871eb562621', 91.5, FALSE, 'Đạt toàn bộ yêu cầu.', FALSE, NOW()),
    -- j-priv-02 IOC B2 Backend/Fullstack
    ('d0000000-0000-4000-8000-000000000092', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 90.0, FALSE, 'Đạt đủ Java, Spring Boot, React và Git.', FALSE, NOW())
ON CONFLICT (job_id, user_id) DO UPDATE SET
    score = EXCLUDED.score, below_minimum = EXCLUDED.below_minimum, detail = EXCLUDED.detail,
    stale = FALSE, computed_at = NOW();
