-- NT-16: Seed 50 tin tuyển dụng (JD) APPROVED phục vụ kiểm thử hiệu năng tìm kiếm
DO $$
DECLARE
    i INT;
    v_job_id UUID;
    v_company_id UUID;
    job_titles TEXT[] := ARRAY[
        'Kỹ sư Java Fullstack Senior',
        'Lập trình viên React & TypeScript',
        'Chuyên viên DevOps & Cloud AWS',
        'Lập trình viên Spring Boot Backend',
        'Kỹ sư Giải pháp Chuyển đổi số',
        'Lập trình viên Python & Data Analytics',
        'Chuyên viên An ninh mạng & Bảo mật',
        'Kỹ sư Mobile Flutter Đa nền tảng',
        'Kỹ sư Cầu nối BrSE Tiếng Nhật N2',
        'Kỹ sư Tự động hóa QA / QC Tester'
    ];
    positions TEXT[] := ARRAY['Backend Developer', 'Frontend Developer', 'DevOps Engineer', 'Fullstack Engineer', 'Data Analyst'];
    cities TEXT[] := ARRAY['Hà Nội', 'Đà Nẵng', 'TP. Hồ Chí Minh'];
    levels TEXT[] := ARRAY['INTERN', 'FRESHER', 'JUNIOR', 'MIDDLE', 'SENIOR'];
    work_modes TEXT[] := ARRAY['ONSITE', 'HYBRID', 'REMOTE'];
    skills_pool TEXT[][] := ARRAY[
        ARRAY['JAVA_CORE', 'Java Core', 'true', '70'],
        ARRAY['SPRING_BOOT', 'Spring Boot', 'true', '65'],
        ARRAY['SQL', 'SQL Database', 'true', '60'],
        ARRAY['GIT', 'Git Version Control', 'false', '50'],
        ARRAY['REACT', 'React Frontend', 'true', '65'],
        ARRAY['JAVASCRIPT', 'JavaScript', 'true', '60'],
        ARRAY['HTML_CSS', 'HTML / CSS', 'false', '50'],
        ARRAY['DOCKER', 'Docker Container', 'true', '60'],
        ARRAY['CI_CD', 'CI/CD Pipeline', 'false', '55'],
        ARRAY['PYTHON', 'Python Programming', 'true', '70'],
        ARRAY['TEAMWORK', 'Teamwork & Communication', 'false', '60']
    ];
    v_title TEXT;
    j INT;
    skill_idx INT;
    skill_data TEXT[];
    num_skills INT;
BEGIN
    -- Lấy công ty đã có theo tax_code hoặc tạo mới công ty mẫu
    SELECT id INTO v_company_id FROM companies WHERE tax_code = '0105982765' LIMIT 1;

    IF v_company_id IS NULL THEN
        v_company_id := '11111111-1111-4111-8111-111111111111';
        INSERT INTO companies (
            id, name, tax_code, industry, size, address, city, website,
            logo_url, description, status, created_by, created_at, updated_at
        ) VALUES (
            v_company_id,
            'Công ty Cổ phần Rikkeisoft',
            '0105982765',
            'Công nghệ thông tin & Phần mềm',
            '1000+',
            'Tầng 21, Tòa nhà Handico, Phạm Hùng, Nam Từ Liêm',
            'Hà Nội',
            'https://rikkeisoft.com',
            'https://api.dicebear.com/7.x/initials/svg?seed=comp1',
            'Tập đoàn công nghệ hàng đầu Việt Nam',
            'ACTIVE',
            'staff1@rikkeijobs.test',
            NOW() - INTERVAL '30 days',
            NOW()
        )
        ON CONFLICT (id) DO UPDATE SET status = 'ACTIVE';
    END IF;

    FOR i IN 1..50 LOOP
        -- Định dạng UUID hex hợp lệ: d0000000-0000-4000-8000-000000000001 -> 000000000032
        v_job_id := ('d0000000-0000-4000-8000-' || lpad(to_hex(i), 12, '0'))::UUID;
        v_title := job_titles[1 + (i % array_length(job_titles, 1))] || ' (Đợt ' || (i % 5 + 1) || ')';

        INSERT INTO jobs (
            id, company_id, title, position, level, type, quantity,
            city, address, work_mode, salary_min, salary_max,
            description, requirements, benefits, deadline, status,
            created_by, created_at, updated_at
        ) VALUES (
            v_job_id,
            v_company_id,
            v_title,
            positions[1 + (i % array_length(positions, 1))],
            levels[1 + (i % array_length(levels, 1))],
            'FULLTIME',
            i % 5 + 2,
            cities[1 + (i % array_length(cities, 1))],
            'Văn phòng Rikkei tại ' || cities[1 + (i % array_length(cities, 1))],
            work_modes[1 + (i % array_length(work_modes, 1))],
            12000000 + ((i % 10) * 2000000),
            25000000 + ((i % 10) * 3000000),
            'Mô tả chi tiết công việc cho vị trí ' || v_title || '. Tham gia các dự án trọng điểm phát triển phần mềm.',
            'Yêu cầu tối thiểu đáp ứng các kỹ năng cốt lõi, tinh thần trách nhiệm cao và khả năng học hỏi công nghệ mới.',
            'Chế độ đãi ngộ cạnh tranh, thưởng dự án, bảo hiểm sức khỏe Rikkei Care, cơ hội on-site Nhật Bản.',
            CURRENT_DATE + INTERVAL '60 days',
            'APPROVED',
            'hr1@rikkeijobs.test',
            NOW() - ((50 - i) * INTERVAL '4 hours'),
            NOW()
        )
        ON CONFLICT (id) DO UPDATE SET
            status = 'APPROVED',
            title = EXCLUDED.title,
            level = EXCLUDED.level,
            type = EXCLUDED.type;

        -- Mỗi JD gán từ 3 đến 7 kỹ năng
        num_skills := 3 + (i % 5);
        FOR j IN 1..num_skills LOOP
            skill_idx := 1 + ((i * 3 + j * 5) % array_length(skills_pool, 1));
            skill_data := skills_pool[skill_idx];

            INSERT INTO job_skills (
                job_id, skill_id, skill_code, skill_name, required, min_score
            ) VALUES (
                v_job_id,
                'sk-seed-' || skill_data[1],
                skill_data[1],
                skill_data[2],
                (skill_data[3] = 'true'),
                skill_data[4]::INT
            )
            ON CONFLICT (job_id, skill_id) DO UPDATE SET
                min_score = EXCLUDED.min_score,
                required = EXCLUDED.required;
        END LOOP;
    END LOOP;
END $$;
