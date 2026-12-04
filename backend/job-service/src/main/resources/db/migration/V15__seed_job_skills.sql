-- V15: Seed Job Skills
-- Skills for jobs created in V14__seed_jobs.sql
-- Assumes skills exist in profile-service with these codes

INSERT INTO job_skills (id, job_id, skill_id, skill_code, skill_name, required, min_score)
VALUES
    -- Java Backend Developer (Rikkei Education)
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440100', 'JAVA', 'Java', true, 70),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440101', 'SPRING_BOOT', 'Spring Boot', true, 70),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440102', 'POSTGRESQL', 'PostgreSQL', true, 60),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440103', 'DOCKER', 'Docker', true, 60),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440104', 'MICROSERVICES', 'Microservices', false, 50),

    -- Frontend React Developer (Rikkei Education)
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440105', 'REACT', 'React', true, 70),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440106', 'TYPESCRIPT', 'TypeScript', true, 70),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440107', 'REDUX', 'Redux', true, 60),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440108', 'REST_API', 'REST API', true, 60),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440109', 'TAILWIND', 'Tailwind CSS', false, 50),

    -- DevOps Engineer (Rikkei Education)
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000003', '550e8400-e29b-41d4-a716-446655440110', 'DOCKER', 'Docker', true, 80),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000003', '550e8400-e29b-41d4-a716-446655440111', 'KUBERNETES', 'Kubernetes', true, 80),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000003', '550e8400-e29b-41d4-a716-446655440112', 'JENKINS', 'Jenkins', true, 70),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000003', '550e8400-e29b-41d4-a716-446655440113', 'TERRAFORM', 'Terraform', true, 70),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000003', '550e8400-e29b-41d4-a716-446655440114', 'AWS', 'Amazon Web Services', true, 70),
    (gen_random_uuid(), 'a0000000-0000-0000-0000-000000000003', '550e8400-e29b-41d4-a716-446655440115', 'CI_CD', 'CI/CD', true, 80),

    -- Fullstack Developer (Rikkei Technology)
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440100', 'JAVA', 'Java', true, 70),
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440101', 'SPRING_BOOT', 'Spring Boot', true, 70),
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440105', 'REACT', 'React', true, 70),
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440106', 'TYPESCRIPT', 'TypeScript', true, 70),
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440102', 'POSTGRESQL', 'PostgreSQL', true, 60),

    -- QA Automation Engineer (Rikkei Technology)
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440116', 'SELENIUM', 'Selenium', true, 70),
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440117', 'CYPRESS', 'Cypress', true, 70),
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440118', 'PLAYWRIGHT', 'Playwright', true, 70),
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440119', 'JAVA', 'Java', true, 60),
    (gen_random_uuid(), 'b0000000-0000-0000-0000-000000000002', '550e8400-e29b-41d4-a716-446655440120', 'PYTHON', 'Python', false, 50),

    -- Business Analyst (Rikkei Solutions)
    (gen_random_uuid(), 'c0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440121', 'SQL', 'SQL', true, 70),
    (gen_random_uuid(), 'c0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440122', 'JIRA', 'Jira', true, 70),
    (gen_random_uuid(), 'c0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440123', 'CONFLUENCE', 'Confluence', true, 60),
    (gen_random_uuid(), 'c0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440124', 'UML', 'UML', true, 60),
    (gen_random_uuid(), 'c0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440125', 'BRD_FRD', 'BRD/FRD Writing', true, 70),

    -- Digital Marketing Specialist (Rikkei Digital)
    (gen_random_uuid(), 'd0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440126', 'FACEBOOK_ADS', 'Facebook Ads', true, 70),
    (gen_random_uuid(), 'd0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440127', 'GOOGLE_ADS', 'Google Ads', true, 70),
    (gen_random_uuid(), 'd0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440128', 'SEO', 'SEO', true, 60),
    (gen_random_uuid(), 'd0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440129', 'GA_GTM', 'Google Analytics / GTM', true, 70),
    (gen_random_uuid(), 'd0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440130', 'CONTENT_MARKETING', 'Content Marketing', true, 60),

    -- IT Trainer (Rikkei Academy)
    (gen_random_uuid(), 'e0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440100', 'JAVA', 'Java', true, 80),
    (gen_random_uuid(), 'e0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440131', 'PYTHON', 'Python', true, 80),
    (gen_random_uuid(), 'e0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440132', 'WEB_DEV', 'Web Development', true, 80),
    (gen_random_uuid(), 'e0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440133', 'MENTORING', 'Mentoring', true, 70),
    (gen_random_uuid(), 'e0000000-0000-0000-0000-000000000001', '550e8400-e29b-41d4-a716-446655440134', 'CURRICULUM_DESIGN', 'Curriculum Design', false, 60)
ON CONFLICT (job_id, skill_code) DO UPDATE SET
    id = EXCLUDED.id,
    skill_id = EXCLUDED.skill_id,
    skill_name = EXCLUDED.skill_name,
    required = EXCLUDED.required,
    min_score = EXCLUDED.min_score;
