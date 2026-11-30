-- NT-16: Seed 1.000 hồ sơ ứng viên PUBLIC phục vụ kiểm thử hiệu năng tìm kiếm
DO $$
DECLARE
    i INT;
    cand_id UUID;
    first_names TEXT[] := ARRAY['Nguyễn', 'Trần', 'Lê', 'Phạm', 'Hoàng', 'Huỳnh', 'Phan', 'Vũ', 'Võ', 'Đặng', 'Bùi', 'Đỗ', 'Hồ', 'Ngô', 'Dương'];
    middle_names TEXT[] := ARRAY['Văn', 'Thị', 'Đức', 'Thành', 'Hải', 'Tuấn', 'Minh', 'Quang', 'Anh', 'Hồng', 'Phương', 'Ngọc'];
    last_names TEXT[] := ARRAY['An', 'Bình', 'Cường', 'Dũng', 'Em', 'Giang', 'Huy', 'Hùng', 'Khánh', 'Long', 'Nam', 'Phong', 'Quân', 'Sơn', 'Thắng', 'Tuấn', 'Việt', 'Xuân'];
    fn TEXT; mn TEXT; ln TEXT; full_nm TEXT;
    all_skills UUID[];
    skill_count INT;
    chosen_skill UUID;
    j INT;
    score_val INT;
    level_val TEXT;
    num_skills_to_assign INT;
BEGIN
    SELECT array_agg(id) INTO all_skills FROM skills;
    skill_count := array_length(all_skills, 1);
    
    -- Nếu chưa có skills trong bảng, seed 20 kỹ năng mặc định
    IF skill_count IS NULL OR skill_count = 0 THEN
        INSERT INTO skills (id, code, name, "group") VALUES
        (gen_random_uuid(), 'JAVA_CORE', 'Java Core', 'Programming'),
        (gen_random_uuid(), 'SPRING_BOOT', 'Spring Boot', 'Framework'),
        (gen_random_uuid(), 'SQL', 'SQL', 'Database'),
        (gen_random_uuid(), 'JAVASCRIPT', 'JavaScript', 'Programming'),
        (gen_random_uuid(), 'REACT', 'React', 'Frontend'),
        (gen_random_uuid(), 'HTML_CSS', 'HTML/CSS', 'Frontend'),
        (gen_random_uuid(), 'GIT', 'Git', 'Tool'),
        (gen_random_uuid(), 'DOCKER', 'Docker', 'DevOps'),
        (gen_random_uuid(), 'KUBERNETES', 'Kubernetes', 'DevOps'),
        (gen_random_uuid(), 'CI_CD', 'CI/CD', 'DevOps'),
        (gen_random_uuid(), 'TESTING', 'Testing', 'Quality'),
        (gen_random_uuid(), 'AGILE', 'Agile/Scrum', 'Process'),
        (gen_random_uuid(), 'COMMUNICATION', 'Communication', 'Soft Skill'),
        (gen_random_uuid(), 'PROBLEM_SOLVING', 'Problem Solving', 'Soft Skill'),
        (gen_random_uuid(), 'TEAMWORK', 'Teamwork', 'Soft Skill'),
        (gen_random_uuid(), 'ENGLISH', 'English', 'Language'),
        (gen_random_uuid(), 'PYTHON', 'Python', 'Programming'),
        (gen_random_uuid(), 'DATA_STRUCTURES', 'Data Structures', 'CS Fundamental'),
        (gen_random_uuid(), 'ALGORITHMS', 'Algorithms', 'CS Fundamental'),
        (gen_random_uuid(), 'DESIGN_PATTERNS', 'Design Patterns', 'Architecture')
        ON CONFLICT (code) DO NOTHING;
        
        SELECT array_agg(id) INTO all_skills FROM skills;
        skill_count := array_length(all_skills, 1);
    END IF;

    FOR i IN 1..1000 LOOP
        -- Định dạng UUID cố định: c0000000-0000-4000-8000-000000000001 -> 0000000003e8
        cand_id := ('c0000000-0000-4000-8000-' || lpad(to_hex(i), 12, '0'))::UUID;
        
        fn := first_names[1 + (i % array_length(first_names, 1))];
        mn := middle_names[1 + ((i * 3) % array_length(middle_names, 1))];
        ln := last_names[1 + ((i * 7) % array_length(last_names, 1))];
        full_nm := fn || ' ' || mn || ' ' || ln;
        
        INSERT INTO candidate_profiles (
            user_id, full_name, dob, gender, phone, email, address,
            avatar_url, headline, visibility, program, student_id,
            class_code, course_name, overall_score, created_at, updated_at
        ) VALUES (
            cand_id,
            full_nm,
            DATE '2000-01-01' + ((i % 1500) * INTERVAL '1 day'),
            CASE WHEN i % 3 = 0 THEN 'Nữ' ELSE 'Nam' END,
            '09' || lpad(i::text, 8, '0'),
            'candidate.load' || i || '@rikkeijobs.loadtest',
            'Số ' || (i % 200 + 1) || ' Đường Giải Phóng, Hà Nội',
            'https://api.dicebear.com/7.x/avataaars/svg?seed=cand-nt16-' || i,
            'Kỹ sư phần mềm xuất sắc khóa K' || (i % 10 + 20) || ', thành thạo công nghệ hiện đại',
            'PUBLIC',
            CASE i % 4
                WHEN 0 THEN 'Lập trình Java Fullstack Chuyên sâu'
                WHEN 1 THEN 'Frontend ReactJS Chuyên nghiệp'
                WHEN 2 THEN 'DevOps & Cloud Computing'
                ELSE 'Kỹ sư Cầu nối Nhật Bản (BrSE)'
            END,
            'STD-LOAD-' || lpad(i::text, 4, '0'),
            'JV-LOAD-' || (i % 5 + 1),
            'Khóa Đào tạo Kỹ sư Rikkei 2026',
            70.0 + (i % 25),
            NOW() - ((1000 - i) * INTERVAL '10 minutes'),
            NOW()
        )
        ON CONFLICT (user_id) DO UPDATE SET
            visibility = 'PUBLIC',
            full_name = EXCLUDED.full_name;

        -- Mỗi ứng viên được gán từ 5 đến 15 kỹ năng ngẫu nhiên
        num_skills_to_assign := 5 + (i % 11);
        
        FOR j IN 1..num_skills_to_assign LOOP
            chosen_skill := all_skills[1 + ((i * 13 + j * 7) % skill_count)];
            score_val := 55 + ((i * 17 + j * 19) % 45);
            level_val := CASE
                WHEN score_val >= 85 THEN 'Nâng cao'
                WHEN score_val >= 75 THEN 'Vững'
                WHEN score_val >= 65 THEN 'Khá'
                ELSE 'Cơ bản'
            END;

            INSERT INTO skill_scores (
                user_id, skill_id, verified_score, self_score, level, updated_at
            ) VALUES (
                cand_id, chosen_skill, score_val, score_val, level_val, NOW()
            )
            ON CONFLICT (user_id, skill_id) DO UPDATE SET
                verified_score = EXCLUDED.verified_score,
                level = EXCLUDED.level;
        END LOOP;
    END LOOP;
END $$;
