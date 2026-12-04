-- V14: Seed Jobs for HR Users
-- Jobs for companies created in V10__seed_companies.sql
-- Updated to match actual database schema

INSERT INTO jobs (
    id, company_id, category_id, location_id, title, position, level, type, quantity,
    city, address, work_mode, salary_min, salary_max, description, requirements, benefits,
    deadline, status, created_by, created_at, updated_at,
    experience_level, job_type, work_location, expires_at
)
VALUES
    -- Rikkei Education (hr1, hr2, ducanhn2810@gmail.com)
    (
        'a0000000-0000-0000-0000-000000000001',
        '11111111-1111-4111-8111-111111111111',
        NULL, -- category_id
        NULL, -- location_id
        'Java Backend Developer',
        'Backend Developer',
        'SENIOR',
        'FULLTIME',
        2,
        'Hà Nội',
        'Tầng 6, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'HYBRID',
        25000000,
        40000000,
        'Phát triển và bảo trì các hệ thống backend Java Spring Boot',
        '3+ năm kinh nghiệm Java, Spring Boot, PostgreSQL, Docker',
        'Lương cạnh tranh, 13th salary, bảo hiểm y tế cao cấp, đào tạo',
        CURRENT_DATE + interval '60 days',
        'APPROVED',
        'system',
        NOW() - interval '10 days',
        NOW() - interval '10 days',
        'SENIOR', -- experience_level (FRESHER, JUNIOR, MIDDLE, SENIOR)
        'FULL_TIME', -- job_type (FULL_TIME, PART_TIME, INTERNSHIP, REMOTE)
        'Tầng 6, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân, Hà Nội', -- work_location
        CURRENT_DATE + interval '60 days' -- expires_at
    ),
    (
        'a0000000-0000-0000-0000-000000000002',
        '11111111-1111-4111-8111-111111111111',
        NULL, -- category_id
        NULL, -- location_id
        'Frontend React Developer',
        'Frontend Developer',
        'MIDDLE',
        'FULLTIME',
        3,
        'Hà Nội',
        'Tầng 6, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'HYBRID',
        18000000,
        30000000,
        'Xây dựng giao diện người dùng với React, TypeScript, Redux',
        '2+ năm kinh nghiệm React, TypeScript, Redux, REST API',
        'Lương cạnh tranh, 13th salary, bảo hiểm y tế cao cấp, đào tạo',
        CURRENT_DATE + interval '45 days',
        'APPROVED',
        'system',
        NOW() - interval '5 days',
        NOW() - interval '5 days',
        'MIDDLE', -- experience_level
        'FULL_TIME', -- job_type
        'Tầng 6, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân, Hà Nội', -- work_location
        CURRENT_DATE + interval '45 days' -- expires_at
    ),
    (
        'a0000000-0000-0000-0000-000000000003',
        '11111111-1111-4111-8111-111111111111',
        NULL, -- category_id
        NULL, -- location_id
        'DevOps Engineer',
        'DevOps Engineer',
        'SENIOR',
        'FULLTIME',
        1,
        'Hà Nội',
        'Tầng 6, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'ONSITE',
        30000000,
        50000000,
        'Quản trị hạ tầng CI/CD, Kubernetes, AWS/GCP',
        '3+ năm kinh nghiệm Docker, Kubernetes, Jenkins, Terraform',
        'Lương cạnh tranh, 13th salary, bảo hiểm y tế cao cấp, đào tạo',
        CURRENT_DATE + interval '30 days',
        'PENDING',
        'system',
        NOW() - interval '2 days',
        NOW() - interval '2 days',
        'SENIOR', -- experience_level
        'FULL_TIME', -- job_type
        'Tầng 6, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân, Hà Nội', -- work_location
        CURRENT_DATE + interval '30 days' -- expires_at
    ),
    -- Rikkei Technology (hr3)
    (
        'b0000000-0000-0000-0000-000000000001',
        '22222222-2222-4222-8222-222222222222',
        NULL, -- category_id
        NULL, -- location_id
        'Fullstack Developer (Java/React)',
        'Fullstack Developer',
        'SENIOR',
        'FULLTIME',
        2,
        'Hà Nội',
        'Tầng 5, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'HYBRID',
        28000000,
        45000000,
        'Phát triển fullstack với Java Spring Boot và React',
        '3+ năm kinh nghiệm Java, React, Spring Boot, PostgreSQL',
        'Lương cạnh tranh, 13th salary, bảo hiểm y tế cao cấp, đào tạo',
        CURRENT_DATE + interval '60 days',
        'APPROVED',
        'system',
        NOW() - interval '15 days',
        NOW() - interval '15 days',
        'SENIOR', -- experience_level
        'FULL_TIME', -- job_type
        'Tầng 5, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân, Hà Nội', -- work_location
        CURRENT_DATE + interval '60 days' -- expires_at
    ),
    (
        'b0000000-0000-0000-0000-000000000002',
        '22222222-2222-4222-8222-222222222222',
        NULL, -- category_id
        NULL, -- location_id
        'QA Automation Engineer',
        'QA Engineer',
        'MIDDLE',
        'FULLTIME',
        2,
        'Hà Nội',
        'Tầng 5, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'HYBRID',
        15000000,
        25000000,
        'Tự động hóa testing với Selenium, Cypress, Playwright',
        '2+ năm kinh nghiệm automation testing, Java/Python',
        'Lương cạnh tranh, 13th salary, bảo hiểm y tế cao cấp, đào tạo',
        CURRENT_DATE + interval '45 days',
        'APPROVED',
        'system',
        NOW() - interval '8 days',
        NOW() - interval '8 days',
        'MIDDLE', -- experience_level
        'FULL_TIME', -- job_type
        'Tầng 5, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân, Hà Nội', -- work_location
        CURRENT_DATE + interval '45 days' -- expires_at
    ),
    -- Rikkei Solutions (hr4)
    (
        'c0000000-0000-0000-0000-000000000001',
        '33333333-3333-4333-8333-333333333333',
        NULL, -- category_id
        NULL, -- location_id
        'Business Analyst',
        'Business Analyst',
        'MIDDLE',
        'FULLTIME',
        1,
        'Hà Nội',
        'Tầng 4, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'ONSITE',
        20000000,
        35000000,
        'Phân tích yêu cầu nghiệp vụ, viết tài liệu BRD, FRD',
        '2+ năm kinh nghiệm BA, SQL, Jira, Confluence, UML',
        'Lương cạnh tranh, 13th salary, bảo hiểm y tế cao cấp, đào tạo',
        CURRENT_DATE + interval '30 days',
        'APPROVED',
        'system',
        NOW() - interval '12 days',
        NOW() - interval '12 days',
        'MIDDLE', -- experience_level
        'FULL_TIME', -- job_type
        'Tầng 4, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân, Hà Nội', -- work_location
        CURRENT_DATE + interval '30 days' -- expires_at
    ),
    -- Rikkei Digital (hr5)
    (
        'd0000000-0000-0000-0000-000000000001',
        '44444444-4444-4444-8444-444444444444',
        NULL, -- category_id
        NULL, -- location_id
        'Digital Marketing Specialist',
        'Marketing Specialist',
        'JUNIOR',
        'FULLTIME',
        2,
        'Hà Nội',
        'Tầng 3, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'HYBRID',
        12000000,
        18000000,
        'Chạy quảng cáo Facebook/Google, SEO, Content marketing',
        '1+ năm kinh nghiệm Digital Marketing, GA, GTM',
        'Lương cạnh tranh, 13th salary, bảo hiểm y tế cao cấp, đào tạo',
        CURRENT_DATE + interval '60 days',
        'APPROVED',
        'system',
        NOW() - interval '20 days',
        NOW() - interval '20 days',
        'JUNIOR', -- experience_level
        'FULL_TIME', -- job_type
        'Tầng 3, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân, Hà Nội', -- work_location
        CURRENT_DATE + interval '60 days' -- expires_at
    ),
    -- Rikkei Academy (hr5)
    (
        'e0000000-0000-0000-0000-000000000001',
        '55555555-5555-4555-8555-555555555555',
        NULL, -- category_id
        NULL, -- location_id
        'IT Trainer (Java/Python)',
        'Trainer',
        'SENIOR',
        'FULLTIME',
        3,
        'Hà Nội',
        'Tầng 2, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'ONSITE',
        25000000,
        40000000,
        'Giảng dạy các khóa học Java, Python, Web Development',
        '3+ năm kinh nghiệm giảng dạy hoặc dev senior có kinh nghiệm mentor',
        'Lương cạnh tranh, 13th salary, bảo hiểm y tế cao cấp, đào tạo',
        CURRENT_DATE + interval '45 days',
        'APPROVED',
        'system',
        NOW() - interval '25 days',
        NOW() - interval '25 days',
        'SENIOR', -- experience_level
        'FULL_TIME', -- job_type
        'Tầng 2, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân, Hà Nội', -- work_location
        CURRENT_DATE + interval '45 days' -- expires_at
    )
ON CONFLICT (id) DO UPDATE SET
    title = EXCLUDED.title,
    position = EXCLUDED.position,
    level = EXCLUDED.level,
    type = EXCLUDED.type,
    quantity = EXCLUDED.quantity,
    city = EXCLUDED.city,
    address = EXCLUDED.address,
    work_mode = EXCLUDED.work_mode,
    salary_min = EXCLUDED.salary_min,
    salary_max = EXCLUDED.salary_max,
    description = EXCLUDED.description,
    requirements = EXCLUDED.requirements,
    benefits = EXCLUDED.benefits,
    deadline = EXCLUDED.deadline,
    status = EXCLUDED.status,
    experience_level = EXCLUDED.experience_level,
    job_type = EXCLUDED.job_type,
    work_location = EXCLUDED.work_location,
    expires_at = EXCLUDED.expires_at,
    updated_at = NOW();