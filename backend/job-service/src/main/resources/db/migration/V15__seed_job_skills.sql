-- V15: Seed Job Skills matching V4 + V6 schema and canonical profile_db skill UUIDs/codes

INSERT INTO job_skills (job_id, skill_id, skill_code, skill_name, required, min_score)
SELECT v.job_id, v.skill_id, v.skill_code, v.skill_name, v.required, v.min_score
FROM (
    VALUES
        -- Java Backend Developer
        ('a0000000-0000-0000-0000-000000000001'::uuid, '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', true, 70),
        ('a0000000-0000-0000-0000-000000000001'::uuid, '5f08e751-8417-4de1-92e4-1c71ddb955be', 'SPRING_BOOT', 'Spring Boot', true, 70),
        ('a0000000-0000-0000-0000-000000000001'::uuid, '830a50d9-0cc3-4a1e-8b52-120811a89b3a', 'POSTGRESQL', 'PostgreSQL', true, 60),
        ('a0000000-0000-0000-0000-000000000001'::uuid, 'e1a2b233-859a-4ea6-b4ee-8ce447b48fe4', 'DOCKER', 'Docker', true, 60),
        ('a0000000-0000-0000-0000-000000000001'::uuid, '6b011908-e64a-4afc-bb12-cb2d84f30005', 'MICROSERVICES', 'Microservices', false, 50),

        -- Frontend React Developer
        ('a0000000-0000-0000-0000-000000000002'::uuid, 'b8a08824-c524-453e-8aad-188c5336ee75', 'REACT', 'React', true, 70),
        ('a0000000-0000-0000-0000-000000000002'::uuid, '5382647b-987f-4854-9d9b-9a847facadfa', 'TYPESCRIPT', 'TypeScript', true, 70),
        ('a0000000-0000-0000-0000-000000000002'::uuid, 'a4f464d6-e44a-4eb1-9a92-08b8ab926089', 'JAVASCRIPT', 'JavaScript', true, 70),
        ('a0000000-0000-0000-0000-000000000002'::uuid, 'd69ea3d3-c60f-4ff6-a152-7511455d6fba', 'REST_API', 'REST API', true, 60),
        ('a0000000-0000-0000-0000-000000000002'::uuid, 'd5ed7b28-9366-4959-9b8b-da78cddf5b0f', 'TAILWIND_CSS', 'Tailwind CSS', false, 50),

        -- DevOps Engineer
        ('a0000000-0000-0000-0000-000000000003'::uuid, 'e1a2b233-859a-4ea6-b4ee-8ce447b48fe4', 'DOCKER', 'Docker', true, 80),
        ('a0000000-0000-0000-0000-000000000003'::uuid, '5cf70de7-aeb5-483b-a1e6-c69bb9f79d43', 'KUBERNETES', 'Kubernetes', true, 80),
        ('a0000000-0000-0000-0000-000000000003'::uuid, '86f97420-e220-4ca8-9f03-8c2920599380', 'TERRAFORM', 'Terraform', true, 70),
        ('a0000000-0000-0000-0000-000000000003'::uuid, 'a383674d-908e-4de3-9aef-1db6ada4e12a', 'AWS', 'AWS Cloud', true, 70),
        ('a0000000-0000-0000-0000-000000000003'::uuid, 'd6a9e8f0-7e5c-4b0b-8d43-99e680851f81', 'CI_CD', 'CI/CD', true, 80),

        -- Fullstack Developer
        ('b0000000-0000-0000-0000-000000000001'::uuid, '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', true, 70),
        ('b0000000-0000-0000-0000-000000000001'::uuid, '5f08e751-8417-4de1-92e4-1c71ddb955be', 'SPRING_BOOT', 'Spring Boot', true, 70),
        ('b0000000-0000-0000-0000-000000000001'::uuid, 'b8a08824-c524-453e-8aad-188c5336ee75', 'REACT', 'React', true, 70),
        ('b0000000-0000-0000-0000-000000000001'::uuid, '5382647b-987f-4854-9d9b-9a847facadfa', 'TYPESCRIPT', 'TypeScript', true, 70),
        ('b0000000-0000-0000-0000-000000000001'::uuid, '830a50d9-0cc3-4a1e-8b52-120811a89b3a', 'POSTGRESQL', 'PostgreSQL', true, 60),

        -- QA Automation Engineer
        ('b0000000-0000-0000-0000-000000000002'::uuid, '0022e33c-e306-4654-a4dc-b8bc48708e4a', 'SELENIUM', 'Selenium', true, 70),
        ('b0000000-0000-0000-0000-000000000002'::uuid, '2a55bc42-2b2f-43d3-9773-f068854de45b', 'PLAYWRIGHT', 'Playwright', true, 70),
        ('b0000000-0000-0000-0000-000000000002'::uuid, '6ae34aaa-853c-43e1-bcbb-fb46b3c6b874', 'TESTING', 'Testing', true, 70),
        ('b0000000-0000-0000-0000-000000000002'::uuid, '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', true, 60),
        ('b0000000-0000-0000-0000-000000000002'::uuid, '2c8db8ac-461e-477b-a604-d38258564034', 'PYTHON', 'Python', false, 50),

        -- Business Analyst
        ('c0000000-0000-0000-0000-000000000001'::uuid, '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', true, 70),
        ('c0000000-0000-0000-0000-000000000001'::uuid, '43cba737-50fa-4ea4-a487-a95fa3c3ad6c', 'COMMUNICATION', 'Communication', true, 70),
        ('c0000000-0000-0000-0000-000000000001'::uuid, 'a4089ef1-e864-42d1-a9f3-6d82bbda1aca', 'TEAMWORK', 'Teamwork', true, 60),

        -- Java Backend Fresher
        ('d0000000-0000-0000-0000-000000000001'::uuid, '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', true, 70),
        ('d0000000-0000-0000-0000-000000000001'::uuid, '5f08e751-8417-4de1-92e4-1c71ddb955be', 'SPRING_BOOT', 'Spring Boot', true, 65),
        ('d0000000-0000-0000-0000-000000000001'::uuid, '1d5a3028-5a3c-41b3-bcd9-fc0e132bb3a6', 'SQL', 'SQL', true, 60),
        ('d0000000-0000-0000-0000-000000000001'::uuid, 'bd71d844-3033-4e68-8662-218cbe216c2a', 'GIT', 'Git', false, 50),

        -- IT Trainer (Java/Python)
        ('e0000000-0000-0000-0000-000000000001'::uuid, '37bf8910-6d44-485b-b927-82a753d27477', 'JAVA_CORE', 'Java Core', true, 80),
        ('e0000000-0000-0000-0000-000000000001'::uuid, '2c8db8ac-461e-477b-a604-d38258564034', 'PYTHON', 'Python', true, 80),
        ('e0000000-0000-0000-0000-000000000001'::uuid, '52ccab3c-2785-4425-bcfc-de94977263a5', 'HTML_CSS', 'HTML/CSS', true, 75),
        ('e0000000-0000-0000-0000-000000000001'::uuid, '43cba737-50fa-4ea4-a487-a95fa3c3ad6c', 'COMMUNICATION', 'Communication', true, 70)
) AS v(job_id, skill_id, skill_code, skill_name, required, min_score)
WHERE EXISTS (SELECT 1 FROM jobs j WHERE j.id = v.job_id)
ON CONFLICT (job_id, skill_id) DO NOTHING;
