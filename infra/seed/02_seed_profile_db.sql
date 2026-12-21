-- =============================================================================
-- 02_seed_profile_db.sql : PROFILE SERVICE SEED DATA (profile_db)
-- Đã tách phần skills/mappings/evidences/scores/badges sang 06_seed_assessment_db.sql (khớp V22 profile-service)
-- =============================================================================
CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE IF NOT EXISTS internships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), user_id UUID NOT NULL, batch_id VARCHAR(100) NOT NULL,
    batch_name VARCHAR(200), group_name VARCHAR(200), topic_name VARCHAR(300), mentor_email VARCHAR(200),
    start_date DATE, end_date DATE, final_score NUMERIC(5,2), synced_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    UNIQUE(user_id, batch_id)
);
CREATE TABLE IF NOT EXISTS internship_tasks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), internship_id UUID NOT NULL REFERENCES internships(id) ON DELETE CASCADE,
    title VARCHAR(300) NOT NULL, accepted_score NUMERIC(5,2), accepted_at TIMESTAMPTZ,
    UNIQUE(internship_id, title)
);
CREATE TABLE IF NOT EXISTS portfolio_projects (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), user_id UUID NOT NULL, source VARCHAR(20) NOT NULL,
    source_ref VARCHAR(100) NOT NULL, name VARCHAR(300) NOT NULL, role VARCHAR(300), created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    UNIQUE(user_id, source, source_ref)
);

-- HS-03 Portfolio extensions
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS internship_id UUID REFERENCES internships(id);
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS description TEXT;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS tech_stack TEXT;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS repo_url VARCHAR(500);
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS demo_url VARCHAR(500);
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS start_date DATE;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS end_date DATE;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS visible BOOLEAN NOT NULL DEFAULT true;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS sort_order INT NOT NULL DEFAULT 0;
ALTER TABLE portfolio_projects ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp();

CREATE INDEX IF NOT EXISTS idx_portfolio_projects_user_id ON portfolio_projects(user_id);
CREATE INDEX IF NOT EXISTS idx_portfolio_projects_internship_id ON portfolio_projects(internship_id);
CREATE INDEX IF NOT EXISTS idx_portfolio_projects_visible_sort ON portfolio_projects(user_id, visible, sort_order);

CREATE TABLE IF NOT EXISTS portfolio_media (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id UUID NOT NULL REFERENCES portfolio_projects(id) ON DELETE CASCADE,
    url VARCHAR(500) NOT NULL,
    media_type VARCHAR(20) NOT NULL CHECK (media_type IN ('IMAGE')),
    sort_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_portfolio_media_project_id ON portfolio_media(project_id);

-- Candidate Profile Tables
CREATE TABLE IF NOT EXISTS candidate_profiles (
    user_id UUID PRIMARY KEY,
    full_name VARCHAR(200),
    dob DATE,
    gender VARCHAR(20),
    phone VARCHAR(50),
    email VARCHAR(200),
    address VARCHAR(500),
    avatar_url VARCHAR(500),
    headline VARCHAR(500),
    summary TEXT,
    program VARCHAR(100),
    class_code VARCHAR(50),
    course_name VARCHAR(200),
    visibility VARCHAR(20) NOT NULL DEFAULT 'PRIVATE' CHECK (visibility IN ('PRIVATE', 'PENDING', 'PUBLIC', 'REJECTED', 'RECRUITER')),
    consent_at TIMESTAMPTZ,
    consent_withdrawn_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    version BIGINT NOT NULL DEFAULT 0
);

-- Nâng cấp database đã tồn tại từ HS-02: CREATE TABLE IF NOT EXISTS ở trên là no-op
-- với bảng đã có, nên cột và ràng buộc mới phải thêm bằng ALTER TABLE.
ALTER TABLE candidate_profiles ADD COLUMN IF NOT EXISTS consent_at TIMESTAMPTZ;
ALTER TABLE candidate_profiles ADD COLUMN IF NOT EXISTS consent_withdrawn_at TIMESTAMPTZ;
ALTER TABLE candidate_profiles ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp();
ALTER TABLE candidate_profiles ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE candidate_profiles DROP CONSTRAINT IF EXISTS candidate_profiles_visibility_check;
ALTER TABLE candidate_profiles ADD CONSTRAINT candidate_profiles_visibility_check
    CHECK (visibility IN ('PRIVATE', 'PENDING', 'PUBLIC', 'REJECTED', 'RECRUITER'));

CREATE TABLE IF NOT EXISTS educations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    school VARCHAR(200) NOT NULL,
    major VARCHAR(200),
    from_date DATE,
    to_date DATE,
    gpa NUMERIC(3,2),
    note TEXT
);

CREATE TABLE IF NOT EXISTS certificates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    name VARCHAR(200) NOT NULL,
    issuer VARCHAR(200),
    issued_at DATE,
    expires_at DATE,
    file_url VARCHAR(500),
    file_type VARCHAR(50)
);

CREATE INDEX IF NOT EXISTS idx_educations_user_id ON educations(user_id);
CREATE INDEX IF NOT EXISTS idx_certificates_user_id ON certificates(user_id);

-- Profile Visibility Workflow Tables
CREATE TABLE IF NOT EXISTS profile_reviews (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    action VARCHAR(20) NOT NULL CHECK (action IN ('SUBMIT','APPROVE','REJECT','WITHDRAW')),
    reason TEXT,
    actor_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_profile_reviews_user_id ON profile_reviews(user_id);

-- Composite index for efficient review history queries (user_id + action + created_at DESC)
CREATE INDEX IF NOT EXISTS idx_profile_reviews_user_action_created
    ON profile_reviews(user_id, action, created_at DESC);

-- Partial unique indexes uq_profile_reviews_user_approve / uq_profile_reviews_user_reject
-- were intentionally removed in V7__fix_profile_reviews_unique_constraints.sql
-- so candidates can re-submit profiles after rejection.
DROP INDEX IF EXISTS uq_profile_reviews_user_approve;
DROP INDEX IF EXISTS uq_profile_reviews_user_reject;

-- Profile edit audit trail (HS-06)
CREATE TABLE IF NOT EXISTS profile_edits (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    field VARCHAR(100) NOT NULL,
    old_value TEXT,
    new_value TEXT,
    reason TEXT NOT NULL,
    staff_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_profile_edits_user_id ON profile_edits(user_id);
CREATE INDEX IF NOT EXISTS idx_profile_edits_staff_id ON profile_edits(staff_id);

-- Composite index for queue: filter by visibility + sort by updated_at (oldest first)
CREATE INDEX IF NOT EXISTS idx_candidate_profiles_visibility_updated
    ON candidate_profiles(visibility, updated_at);

-- File metadata (chứng chỉ, ảnh minh chứng, ảnh đại diện)
CREATE TABLE IF NOT EXISTS files (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    size_bytes BIGINT NOT NULL CHECK (size_bytes > 0),
    storage_path VARCHAR(500) NOT NULL,
    purpose VARCHAR(30) NOT NULL CHECK (purpose IN ('CERTIFICATE', 'EVIDENCE', 'AVATAR')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp()
);

CREATE INDEX IF NOT EXISTS idx_files_user_id ON files(user_id);

-- Nhật ký đồng bộ định kỳ từ các hệ thống nguồn
CREATE TABLE IF NOT EXISTS sync_runs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    started_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    completed_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL CHECK (status IN ('RUNNING', 'SUCCESS', 'PARTIAL', 'FAILED')),
    error TEXT,
    trigger VARCHAR(20) DEFAULT 'MANUAL',
    user_id UUID,
    finished_at TIMESTAMPTZ,
    counts JSONB DEFAULT '{}'::jsonb
);

ALTER TABLE sync_runs ADD COLUMN IF NOT EXISTS trigger VARCHAR(20) DEFAULT 'MANUAL';
ALTER TABLE sync_runs ADD COLUMN IF NOT EXISTS user_id UUID;
ALTER TABLE sync_runs ADD COLUMN IF NOT EXISTS finished_at TIMESTAMPTZ;
ALTER TABLE sync_runs ADD COLUMN IF NOT EXISTS counts JSONB DEFAULT '{}'::jsonb;

-- Chi tiết từng nguồn trong một lượt đồng bộ (một nguồn lỗi không dừng cả lượt)
CREATE TABLE IF NOT EXISTS sync_run_sources (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id UUID NOT NULL REFERENCES sync_runs(id) ON DELETE CASCADE,
    source VARCHAR(20) NOT NULL CHECK (source IN ('LMS', 'EXAM', 'PM')),
    status VARCHAR(20) NOT NULL CHECK (status IN ('RUNNING', 'SUCCESS', 'FAILED')),
    started_at TIMESTAMPTZ NOT NULL DEFAULT transaction_timestamp(),
    completed_at TIMESTAMPTZ,
    records_processed INT NOT NULL DEFAULT 0,
    error TEXT,
    UNIQUE (run_id, source)
);

CREATE INDEX IF NOT EXISTS idx_sync_run_sources_run_id ON sync_run_sources(run_id);
CREATE INDEX IF NOT EXISTS idx_candidate_profiles_visibility ON candidate_profiles(visibility);

-- 3. 40 Candidate Profiles (Khớp 100% UUID từ clean_and_sync_users.sql)
INSERT INTO candidate_profiles (user_id, full_name, dob, gender, phone, email, address, avatar_url, headline, summary, program, class_code, course_name, visibility, consent_at, updated_at) VALUES
    ('ed854c07-f3eb-48f1-a186-4e7135f54645', 'Nguyễn Văn An', '1999-01-01', 'MALE', '0912345600', 'candidate1@rikkeijobs.test', 'Số 10 Nguyễn Trãi, Hà Nội', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate1', 'Java Backend Developer | Học viên Rikkei Academy (RA-JAVA-2026)', 'Ứng viên Nguyễn Văn An hoàn thành chương trình Lập trình Java Fullstack Chuyên sâu tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Java Fullstack Chuyên sâu', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PUBLIC', NOW() - interval '30 days', NOW() - interval '0 days'),
    ('797c5663-386b-4e96-9112-6d3e414b4449', 'Trần Thị Bình', '2000-02-04', 'FEMALE', '0912345737', 'candidate2@rikkeijobs.test', 'Số 11 Nguyễn Trãi, Đà Nẵng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate2', 'Frontend React Developer | Học viên Rikkei Academy (RA-FE-2026)', 'Ứng viên Trần Thị Bình hoàn thành chương trình Lập trình Web Frontend Chuyên nghiệp tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Web Frontend Chuyên nghiệp', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React', 'PUBLIC', NOW() - interval '29 days', NOW() - interval '1 days'),
    ('4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Lê Hoàng Cường', '2001-03-07', 'MALE', '0912345874', 'candidate3@rikkeijobs.test', 'Số 12 Nguyễn Trãi, TP. Hồ Chí Minh', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate3', 'Fullstack Software Engineer | Học viên Rikkei Academy (RA-FS-2026)', 'Ứng viên Lê Hoàng Cường hoàn thành chương trình Đào tạo Kỹ sư Phần mềm Toàn diện tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Đào tạo Kỹ sư Phần mềm Toàn diện', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack', 'PUBLIC', NOW() - interval '28 days', NOW() - interval '2 days'),
    ('f848319f-9e6e-4815-a697-2fe2400fd32f', 'Phạm Thu Dung', '2002-04-10', 'FEMALE', '0912346011', 'candidate4@rikkeijobs.test', 'Số 13 Nguyễn Trãi, Hải Phòng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate4', 'AI & Data Engineer | Học viên Rikkei Academy (RA-AI-2026)', 'Ứng viên Phạm Thu Dung hoàn thành chương trình Kỹ sư Dữ liệu & AI Khởi tạo tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Dữ liệu & AI Khởi tạo', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data', 'PUBLIC', NOW() - interval '27 days', NOW() - interval '3 days'),
    ('6257a31f-e618-4ec1-ad25-67574b41a04e', 'Vũ Đức Giang', '2003-05-13', 'MALE', '0912346148', 'candidate5@rikkeijobs.test', 'Số 14 Nguyễn Trãi, Huế', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate5', 'Mobile App Developer | Học viên Rikkei Academy (RA-MOB-2026)', 'Ứng viên Vũ Đức Giang hoàn thành chương trình Lập trình Di động Đa nền tảng tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Di động Đa nền tảng', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native', 'PUBLIC', NOW() - interval '26 days', NOW() - interval '4 days'),
    ('c633fa6f-51e7-4257-a13b-9bc051acab55', 'Đỗ Thị Hương', '2004-06-16', 'FEMALE', '0912346285', 'candidate6@rikkeijobs.test', 'Số 15 Nguyễn Trãi, Hà Nội', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate6', 'QA Automation Engineer | Học viên Rikkei Academy (RA-QA-2026)', 'Ứng viên Đỗ Thị Hương hoàn thành chương trình Kiểm thử Phần mềm & Tự động hóa QA/QC tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động', 'PUBLIC', NOW() - interval '25 days', NOW() - interval '5 days'),
    ('41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'Hoàng Văn Hải', '1999-07-19', 'MALE', '0912346422', 'candidate7@rikkeijobs.test', 'Số 16 Nguyễn Trãi, Đà Nẵng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate7', 'DevOps & Cloud Engineer | Học viên Rikkei Academy (RA-CLOUD-2026)', 'Ứng viên Hoàng Văn Hải hoàn thành chương trình Kỹ sư Điện toán Đám mây & DevOps tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Điện toán Đám mây & DevOps', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS', 'PUBLIC', NOW() - interval '24 days', NOW() - interval '6 days'),
    ('7d26abe3-98c9-4af8-a904-e57f81783d54', 'Bùi Thị Khánh', '2000-08-22', 'FEMALE', '0912346559', 'candidate8@rikkeijobs.test', 'Số 17 Nguyễn Trãi, TP. Hồ Chí Minh', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate8', 'Golang Backend Developer | Học viên Rikkei Academy (RA-GO-2026)', 'Ứng viên Bùi Thị Khánh hoàn thành chương trình Lập trình Golang & Microservices Hiệu năng cao tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Golang & Microservices Hiệu năng cao', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer', 'PUBLIC', NOW() - interval '23 days', NOW() - interval '7 days'),
    ('6f7d791c-8ef0-4404-ab53-5871eb562621', 'Đặng Quốc Khánh', '2001-09-25', 'MALE', '0912346696', 'candidate9@rikkeijobs.test', 'Số 18 Nguyễn Trãi, Hải Phòng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate9', 'Java Backend Developer | Học viên Rikkei Academy (RA-JAVA-2026)', 'Ứng viên Đặng Quốc Khánh hoàn thành chương trình Lập trình Java Fullstack Chuyên sâu tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Java Fullstack Chuyên sâu', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PUBLIC', NOW() - interval '22 days', NOW() - interval '8 days'),
    ('1c1cae0c-2691-4876-a05e-e1c133a1f013', 'Ngô Mai Linh', '2002-10-01', 'FEMALE', '0912346833', 'candidate10@rikkeijobs.test', 'Số 19 Nguyễn Trãi, Huế', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate10', 'Frontend React Developer | Học viên Rikkei Academy (RA-FE-2026)', 'Ứng viên Ngô Mai Linh hoàn thành chương trình Lập trình Web Frontend Chuyên nghiệp tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Web Frontend Chuyên nghiệp', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React', 'PUBLIC', NOW() - interval '21 days', NOW() - interval '9 days'),
    ('84e1f7fb-48da-480c-ab2a-799f6d931982', 'Dương Văn Long', '2003-11-04', 'MALE', '0912346970', 'candidate11@rikkeijobs.test', 'Số 20 Nguyễn Trãi, Hà Nội', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate11', 'Fullstack Software Engineer | Học viên Rikkei Academy (RA-FS-2026)', 'Ứng viên Dương Văn Long hoàn thành chương trình Đào tạo Kỹ sư Phần mềm Toàn diện tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Đào tạo Kỹ sư Phần mềm Toàn diện', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack', 'PUBLIC', NOW() - interval '20 days', NOW() - interval '0 days'),
    ('47687ff7-7211-405f-a081-230fad46f127', 'Lý Thị Minh', '2004-12-07', 'FEMALE', '0912347107', 'candidate12@rikkeijobs.test', 'Số 21 Nguyễn Trãi, Đà Nẵng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate12', 'AI & Data Engineer | Học viên Rikkei Academy (RA-AI-2026)', 'Ứng viên Lý Thị Minh hoàn thành chương trình Kỹ sư Dữ liệu & AI Khởi tạo tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Dữ liệu & AI Khởi tạo', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data', 'PUBLIC', NOW() - interval '19 days', NOW() - interval '1 days'),
    ('a3692669-b304-40c2-a999-50695e5fedb6', 'Trịnh Văn Nam', '1999-01-10', 'MALE', '0912347244', 'candidate13@rikkeijobs.test', 'Số 22 Nguyễn Trãi, TP. Hồ Chí Minh', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate13', 'Mobile App Developer | Học viên Rikkei Academy (RA-MOB-2026)', 'Ứng viên Trịnh Văn Nam hoàn thành chương trình Lập trình Di động Đa nền tảng tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Di động Đa nền tảng', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native', 'PUBLIC', NOW() - interval '18 days', NOW() - interval '2 days'),
    ('f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'Phan Thị Nga', '2000-02-13', 'FEMALE', '0912347381', 'candidate14@rikkeijobs.test', 'Số 23 Nguyễn Trãi, Hải Phòng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate14', 'QA Automation Engineer | Học viên Rikkei Academy (RA-QA-2026)', 'Ứng viên Phan Thị Nga hoàn thành chương trình Kiểm thử Phần mềm & Tự động hóa QA/QC tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động', 'PUBLIC', NOW() - interval '17 days', NOW() - interval '3 days'),
    ('988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'Tạ Hoàng Phúc', '2001-03-16', 'MALE', '0912347518', 'candidate15@rikkeijobs.test', 'Số 24 Nguyễn Trãi, Huế', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate15', 'DevOps & Cloud Engineer | Học viên Rikkei Academy (RA-CLOUD-2026)', 'Ứng viên Tạ Hoàng Phúc hoàn thành chương trình Kỹ sư Điện toán Đám mây & DevOps tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Điện toán Đám mây & DevOps', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS', 'PUBLIC', NOW() - interval '16 days', NOW() - interval '4 days'),
    ('56de20bd-ad10-4cd8-a732-7d41b40b6734', 'Cao Thị Quỳnh', '2002-04-19', 'FEMALE', '0912347655', 'candidate16@rikkeijobs.test', 'Số 25 Nguyễn Trãi, Hà Nội', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate16', 'Golang Backend Developer | Học viên Rikkei Academy (RA-GO-2026)', 'Ứng viên Cao Thị Quỳnh hoàn thành chương trình Lập trình Golang & Microservices Hiệu năng cao tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Golang & Microservices Hiệu năng cao', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer', 'PUBLIC', NOW() - interval '15 days', NOW() - interval '5 days'),
    ('7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'Lương Văn Sơn', '2003-05-22', 'MALE', '0912347792', 'candidate17@rikkeijobs.test', 'Số 26 Nguyễn Trãi, Đà Nẵng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate17', 'Java Backend Developer | Học viên Rikkei Academy (RA-JAVA-2026)', 'Ứng viên Lương Văn Sơn hoàn thành chương trình Lập trình Java Fullstack Chuyên sâu tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Java Fullstack Chuyên sâu', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PUBLIC', NOW() - interval '14 days', NOW() - interval '6 days'),
    ('984682cd-5097-4e07-aea4-7f6e423a80d5', 'Trương Mỹ Tâm', '2004-06-25', 'FEMALE', '0912347929', 'candidate18@rikkeijobs.test', 'Số 27 Nguyễn Trãi, TP. Hồ Chí Minh', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate18', 'Frontend React Developer | Học viên Rikkei Academy (RA-FE-2026)', 'Ứng viên Trương Mỹ Tâm hoàn thành chương trình Lập trình Web Frontend Chuyên nghiệp tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Web Frontend Chuyên nghiệp', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React', 'PUBLIC', NOW() - interval '13 days', NOW() - interval '7 days'),
    ('0539425d-c9ea-42ad-a526-af16615ee51e', 'Đoàn Quốc Thắng', '1999-07-01', 'MALE', '0912348066', 'candidate19@rikkeijobs.test', 'Số 28 Nguyễn Trãi, Hải Phòng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate19', 'Fullstack Software Engineer | Học viên Rikkei Academy (RA-FS-2026)', 'Ứng viên Đoàn Quốc Thắng hoàn thành chương trình Đào tạo Kỹ sư Phần mềm Toàn diện tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Đào tạo Kỹ sư Phần mềm Toàn diện', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack', 'PUBLIC', NOW() - interval '12 days', NOW() - interval '8 days'),
    ('4b20ea51-eba8-4087-a312-b142beefc5b7', 'Hà Thị Trang', '2000-08-04', 'FEMALE', '0912348203', 'candidate20@rikkeijobs.test', 'Số 29 Nguyễn Trãi, Huế', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate20', 'AI & Data Engineer | Học viên Rikkei Academy (RA-AI-2026)', 'Ứng viên Hà Thị Trang hoàn thành chương trình Kỹ sư Dữ liệu & AI Khởi tạo tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Dữ liệu & AI Khởi tạo', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data', 'PUBLIC', NOW() - interval '11 days', NOW() - interval '9 days'),
    ('0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'Đinh Văn Tuấn', '2001-09-07', 'MALE', '0912348340', 'candidate21@rikkeijobs.test', 'Số 30 Nguyễn Trãi, Hà Nội', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate21', 'Mobile App Developer | Học viên Rikkei Academy (RA-MOB-2026)', 'Ứng viên Đinh Văn Tuấn hoàn thành chương trình Lập trình Di động Đa nền tảng tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Di động Đa nền tảng', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native', 'PUBLIC', NOW() - interval '30 days', NOW() - interval '0 days'),
    ('550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'Mai Thị Uyên', '2002-10-10', 'FEMALE', '0912348477', 'candidate22@rikkeijobs.test', 'Số 31 Nguyễn Trãi, Đà Nẵng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate22', 'QA Automation Engineer | Học viên Rikkei Academy (RA-QA-2026)', 'Ứng viên Mai Thị Uyên hoàn thành chương trình Kiểm thử Phần mềm & Tự động hóa QA/QC tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động', 'PUBLIC', NOW() - interval '29 days', NOW() - interval '1 days'),
    ('315a14b5-f83c-42bc-a038-39cf8340bf3a', 'Lưu Văn Việt', '2003-11-13', 'MALE', '0912348614', 'candidate23@rikkeijobs.test', 'Số 32 Nguyễn Trãi, TP. Hồ Chí Minh', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate23', 'DevOps & Cloud Engineer | Học viên Rikkei Academy (RA-CLOUD-2026)', 'Ứng viên Lưu Văn Việt hoàn thành chương trình Kỹ sư Điện toán Đám mây & DevOps tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Điện toán Đám mây & DevOps', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS', 'PUBLIC', NOW() - interval '28 days', NOW() - interval '2 days'),
    ('be569c29-d7e0-482e-a485-654f2511098e', 'Đào Thị Xuân', '2004-12-16', 'FEMALE', '0912348751', 'candidate24@rikkeijobs.test', 'Số 33 Nguyễn Trãi, Hải Phòng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate24', 'Golang Backend Developer | Học viên Rikkei Academy (RA-GO-2026)', 'Ứng viên Đào Thị Xuân hoàn thành chương trình Lập trình Golang & Microservices Hiệu năng cao tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Golang & Microservices Hiệu năng cao', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer', 'PUBLIC', NOW() - interval '27 days', NOW() - interval '3 days'),
    ('85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'Chu Văn Yên', '1999-01-19', 'MALE', '0912348888', 'candidate25@rikkeijobs.test', 'Số 34 Nguyễn Trãi, Huế', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate25', 'Java Backend Developer | Học viên Rikkei Academy (RA-JAVA-2026)', 'Ứng viên Chu Văn Yên hoàn thành chương trình Lập trình Java Fullstack Chuyên sâu tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Java Fullstack Chuyên sâu', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PUBLIC', NOW() - interval '26 days', NOW() - interval '4 days'),
    ('33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'Quách Bảo Anh', '2000-02-22', 'MALE', '0912349025', 'candidate26@rikkeijobs.test', 'Số 35 Nguyễn Trãi, Hà Nội', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate26', 'Frontend React Developer | Học viên Rikkei Academy (RA-FE-2026)', 'Ứng viên Quách Bảo Anh hoàn thành chương trình Lập trình Web Frontend Chuyên nghiệp tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Web Frontend Chuyên nghiệp', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React', 'PENDING', NOW() - interval '25 days', NOW() - interval '5 days'),
    ('03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'Thân Đức Bình', '2001-03-25', 'MALE', '0912349162', 'candidate27@rikkeijobs.test', 'Số 36 Nguyễn Trãi, Đà Nẵng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate27', 'Fullstack Software Engineer | Học viên Rikkei Academy (RA-FS-2026)', 'Ứng viên Thân Đức Bình hoàn thành chương trình Đào tạo Kỹ sư Phần mềm Toàn diện tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Đào tạo Kỹ sư Phần mềm Toàn diện', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack', 'PENDING', NOW() - interval '24 days', NOW() - interval '6 days'),
    ('e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'Diệp Thanh Châu', '2002-04-01', 'MALE', '0912349299', 'candidate28@rikkeijobs.test', 'Số 37 Nguyễn Trãi, TP. Hồ Chí Minh', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate28', 'AI & Data Engineer | Học viên Rikkei Academy (RA-AI-2026)', 'Ứng viên Diệp Thanh Châu hoàn thành chương trình Kỹ sư Dữ liệu & AI Khởi tạo tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Dữ liệu & AI Khởi tạo', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data', 'PENDING', NOW() - interval '23 days', NOW() - interval '7 days'),
    ('26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'Nghiêm Văn Dũng', '2003-05-04', 'MALE', '0912349436', 'candidate29@rikkeijobs.test', 'Số 38 Nguyễn Trãi, Hải Phòng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate29', 'Mobile App Developer | Học viên Rikkei Academy (RA-MOB-2026)', 'Ứng viên Nghiêm Văn Dũng hoàn thành chương trình Lập trình Di động Đa nền tảng tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Di động Đa nền tảng', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native', 'PENDING', NOW() - interval '22 days', NOW() - interval '8 days'),
    ('5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'Khổng Thị Hà', '2004-06-07', 'FEMALE', '0912349573', 'candidate30@rikkeijobs.test', 'Số 39 Nguyễn Trãi, Huế', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate30', 'QA Automation Engineer | Học viên Rikkei Academy (RA-QA-2026)', 'Ứng viên Khổng Thị Hà hoàn thành chương trình Kiểm thử Phần mềm & Tự động hóa QA/QC tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động', 'PENDING', NOW() - interval '21 days', NOW() - interval '9 days'),
    ('98da37df-6ea3-439a-a76b-356a87e3c39b', 'La Minh Khang', '1999-07-10', 'MALE', '0912349710', 'candidate31@rikkeijobs.test', 'Số 40 Nguyễn Trãi, Hà Nội', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate31', 'DevOps & Cloud Engineer | Học viên Rikkei Academy (RA-CLOUD-2026)', 'Ứng viên La Minh Khang hoàn thành chương trình Kỹ sư Điện toán Đám mây & DevOps tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Điện toán Đám mây & DevOps', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS', 'PRIVATE', NULL, NOW() - interval '0 days'),
    ('55c98170-fe5f-49bf-af88-812dc97231fa', 'Ôn Thị Liên', '2000-08-13', 'FEMALE', '0912349847', 'candidate32@rikkeijobs.test', 'Số 41 Nguyễn Trãi, Đà Nẵng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate32', 'Golang Backend Developer | Học viên Rikkei Academy (RA-GO-2026)', 'Ứng viên Ôn Thị Liên hoàn thành chương trình Lập trình Golang & Microservices Hiệu năng cao tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Golang & Microservices Hiệu năng cao', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer', 'PRIVATE', NULL, NOW() - interval '1 days'),
    ('a68f2877-ef24-461c-abbf-090bb2a7c579', 'Phí Văn Nghĩa', '2001-09-16', 'MALE', '0912349984', 'candidate33@rikkeijobs.test', 'Số 42 Nguyễn Trãi, TP. Hồ Chí Minh', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate33', 'Java Backend Developer | Học viên Rikkei Academy (RA-JAVA-2026)', 'Ứng viên Phí Văn Nghĩa hoàn thành chương trình Lập trình Java Fullstack Chuyên sâu tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Java Fullstack Chuyên sâu', 'RA-JAVA-2026', 'Khóa đào tạo Kỹ sư Phần mềm Java', 'PRIVATE', NULL, NOW() - interval '2 days'),
    ('f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'Thiều Thị Oanh', '2002-10-19', 'FEMALE', '0912350121', 'candidate34@rikkeijobs.test', 'Số 43 Nguyễn Trãi, Hải Phòng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate34', 'Frontend React Developer | Học viên Rikkei Academy (RA-FE-2026)', 'Ứng viên Thiều Thị Oanh hoàn thành chương trình Lập trình Web Frontend Chuyên nghiệp tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Web Frontend Chuyên nghiệp', 'RA-FE-2026', 'Khóa đào tạo Chuyên viên Frontend React', 'PRIVATE', NULL, NOW() - interval '3 days'),
    ('79518343-7d11-463f-a6ef-b199d83106da', 'Doãn Quốc Phong', '2003-11-22', 'MALE', '0912350258', 'candidate35@rikkeijobs.test', 'Số 44 Nguyễn Trãi, Huế', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate35', 'Fullstack Software Engineer | Học viên Rikkei Academy (RA-FS-2026)', 'Ứng viên Doãn Quốc Phong hoàn thành chương trình Đào tạo Kỹ sư Phần mềm Toàn diện tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Đào tạo Kỹ sư Phần mềm Toàn diện', 'RA-FS-2026', 'Khóa đào tạo Kỹ sư Phần mềm Fullstack', 'PRIVATE', NULL, NOW() - interval '4 days'),
    ('f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'Triệu Thị Quyên', '2004-12-25', 'FEMALE', '0912350395', 'candidate36@rikkeijobs.test', 'Số 45 Nguyễn Trãi, Hà Nội', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate36', 'AI & Data Engineer | Học viên Rikkei Academy (RA-AI-2026)', 'Ứng viên Triệu Thị Quyên hoàn thành chương trình Kỹ sư Dữ liệu & AI Khởi tạo tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Dữ liệu & AI Khởi tạo', 'RA-AI-2026', 'Khóa đào tạo Kỹ sư Trí tuệ Nhân tạo & Data', 'PRIVATE', NULL, NOW() - interval '5 days'),
    ('e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'Hứa Văn Thành', '1999-01-01', 'MALE', '0912350532', 'candidate37@rikkeijobs.test', 'Số 46 Nguyễn Trãi, Đà Nẵng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate37', 'Mobile App Developer | Học viên Rikkei Academy (RA-MOB-2026)', 'Ứng viên Hứa Văn Thành hoàn thành chương trình Lập trình Di động Đa nền tảng tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Di động Đa nền tảng', 'RA-MOB-2026', 'Khóa đào tạo Lập trình Di động Flutter & React Native', 'REJECTED', NOW() - interval '14 days', NOW() - interval '6 days'),
    ('754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'Uông Thị Thảo', '2000-02-04', 'FEMALE', '0912350669', 'candidate38@rikkeijobs.test', 'Số 47 Nguyễn Trãi, TP. Hồ Chí Minh', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate38', 'QA Automation Engineer | Học viên Rikkei Academy (RA-QA-2026)', 'Ứng viên Uông Thị Thảo hoàn thành chương trình Kiểm thử Phần mềm & Tự động hóa QA/QC tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', 'RA-QA-2026', 'Khóa đào tạo Chuyên viên Kiểm thử Tự động', 'REJECTED', NOW() - interval '13 days', NOW() - interval '7 days'),
    ('172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'Nông Văn Tiến', '2001-03-07', 'MALE', '0912350806', 'candidate39@rikkeijobs.test', 'Số 48 Nguyễn Trãi, Hải Phòng', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate39', 'DevOps & Cloud Engineer | Học viên Rikkei Academy (RA-CLOUD-2026)', 'Ứng viên Nông Văn Tiến hoàn thành chương trình Kỹ sư Điện toán Đám mây & DevOps tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Kỹ sư Điện toán Đám mây & DevOps', 'RA-CLOUD-2026', 'Khóa đào tạo Kỹ sư DevOps & Cloud AWS', 'RECRUITER', NOW() - interval '12 days', NOW() - interval '8 days'),
    ('1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'Vi Thị Yến', '2002-04-10', 'FEMALE', '0912350943', 'candidate40@rikkeijobs.test', 'Số 49 Nguyễn Trãi, Huế', 'https://api.dicebear.com/7.x/avataaars/svg?seed=candidate40', 'Golang Backend Developer | Học viên Rikkei Academy (RA-GO-2026)', 'Ứng viên Vi Thị Yến hoàn thành chương trình Lập trình Golang & Microservices Hiệu năng cao tại Rikkei Academy, có tư duy lập trình vững và kinh nghiệm thực chiến dự án IOC.', 'Lập trình Golang & Microservices Hiệu năng cao', 'RA-GO-2026', 'Khóa đào tạo Golang Backend Developer', 'RECRUITER', NOW() - interval '11 days', NOW() - interval '9 days')
ON CONFLICT (user_id) DO UPDATE SET full_name = EXCLUDED.full_name, email = EXCLUDED.email, headline = EXCLUDED.headline, program = EXCLUDED.program, class_code = EXCLUDED.class_code, course_name = EXCLUDED.course_name, visibility = EXCLUDED.visibility, updated_at = NOW();

-- 4. 70 Educations
INSERT INTO educations (id, user_id, school, major, from_date, to_date, gpa, note) VALUES
    ('7886779c-35cd-4fc4-9ea9-ced8257e9a92', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'Rikkei Academy', 'Lập trình Java Fullstack Chuyên sâu', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('83fdcfec-eed8-4557-b7f4-d30c65de5809', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'Đại học Bách Khoa Hà Nội', 'Kỹ thuật phần mềm', '2020-09-01', '2024-06-30', 3.00, 'Tốt nghiệp loại Khá/Giỏi'),
    ('478d8964-bec6-4f51-8bc5-aaefec1eaeae', '797c5663-386b-4e96-9112-6d3e414b4449', 'Rikkei Academy', 'Lập trình Web Frontend Chuyên nghiệp', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('1db21be1-6a5b-47b2-b1fb-60b0e7826d81', '797c5663-386b-4e96-9112-6d3e414b4449', 'Đại học Công nghệ - ĐHQGHN', 'Khoa học máy tính', '2020-09-01', '2024-06-30', 3.50, 'Tốt nghiệp loại Khá/Giỏi'),
    ('c46b444e-2ef2-4ddb-baf1-a80ca6458493', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Rikkei Academy', 'Đào tạo Kỹ sư Phần mềm Toàn diện', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('535f4566-e042-4ae3-b2f9-f8fd14bfc171', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Học viện Công nghệ Bưu chính Viễn thông', 'Hệ thống thông tin', '2020-09-01', '2024-06-30', 3.10, 'Tốt nghiệp loại Khá/Giỏi'),
    ('9fb4e9a5-01b9-4f9a-a1f1-d9e6b7635871', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'Rikkei Academy', 'Kỹ sư Dữ liệu & AI Khởi tạo', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('952f9803-c0ee-492d-9521-9b9733dd34e3', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'Đại học Bách Khoa Đà Nẵng', 'An toàn thông tin', '2020-09-01', '2024-06-30', 3.60, 'Tốt nghiệp loại Khá/Giỏi'),
    ('fba80190-5ebf-406e-8e79-4c2f53400665', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'Rikkei Academy', 'Lập trình Di động Đa nền tảng', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('c022cdff-5d04-4a1a-aadd-f848ce32bf2b', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'Đại học Công nghệ Thông tin - ĐHQG TP.HCM', 'Trí tuệ nhân tạo', '2020-09-01', '2024-06-30', 3.20, 'Tốt nghiệp loại Khá/Giỏi'),
    ('604721f1-9345-4d23-a138-978e4f1a9aad', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'Rikkei Academy', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('c6578301-88ef-4d58-a411-f43880f281bb', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'Đại học Khoa học Tự nhiên TP.HCM', 'Công nghệ thông tin', '2020-09-01', '2024-06-30', 3.70, 'Tốt nghiệp loại Khá/Giỏi'),
    ('f957beee-c332-4fd8-b70a-2cdff5383e5a', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'Rikkei Academy', 'Kỹ sư Điện toán Đám mây & DevOps', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('2fe8b548-d5cb-4d31-9db3-05be64ba9864', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'Đại học FPT', 'Kỹ thuật phần mềm', '2020-09-01', '2024-06-30', 3.30, 'Tốt nghiệp loại Khá/Giỏi'),
    ('55898356-f390-46f6-8754-4fc038ac7243', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'Rikkei Academy', 'Lập trình Golang & Microservices Hiệu năng cao', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('ae30fdaf-f153-4bdb-9ff5-c97114cd6671', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'Đại học Giao thông Vận tải', 'Khoa học máy tính', '2020-09-01', '2024-06-30', 3.80, 'Tốt nghiệp loại Khá/Giỏi'),
    ('349b38d7-70f0-4451-8693-553808f6f7d8', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'Rikkei Academy', 'Lập trình Java Fullstack Chuyên sâu', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('b22e90d9-a0f3-4a0f-8562-edb2097eaf6d', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'Đại học Bách Khoa Hà Nội', 'Hệ thống thông tin', '2020-09-01', '2024-06-30', 3.40, 'Tốt nghiệp loại Khá/Giỏi'),
    ('8dc55478-c0e3-45fa-a0d0-0c3bdbe1d7e1', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'Rikkei Academy', 'Lập trình Web Frontend Chuyên nghiệp', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('fa443889-2480-4270-8937-1f98b206cf18', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'Đại học Công nghệ - ĐHQGHN', 'An toàn thông tin', '2020-09-01', '2024-06-30', 3.00, 'Tốt nghiệp loại Khá/Giỏi'),
    ('9cca27f9-fa2d-43a9-bac3-e30ab3eeac7c', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'Rikkei Academy', 'Đào tạo Kỹ sư Phần mềm Toàn diện', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('82adf585-d5a0-4425-bdbc-3ea6200a8f23', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'Học viện Công nghệ Bưu chính Viễn thông', 'Trí tuệ nhân tạo', '2020-09-01', '2024-06-30', 3.50, 'Tốt nghiệp loại Khá/Giỏi'),
    ('cbd80213-e91c-42e9-b028-87547a3d7de3', '47687ff7-7211-405f-a081-230fad46f127', 'Rikkei Academy', 'Kỹ sư Dữ liệu & AI Khởi tạo', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('5f4957bb-c453-4240-982f-334333d7d486', '47687ff7-7211-405f-a081-230fad46f127', 'Đại học Bách Khoa Đà Nẵng', 'Công nghệ thông tin', '2020-09-01', '2024-06-30', 3.10, 'Tốt nghiệp loại Khá/Giỏi'),
    ('fe9adb81-7ec9-403d-b20c-6111084fed43', 'a3692669-b304-40c2-a999-50695e5fedb6', 'Rikkei Academy', 'Lập trình Di động Đa nền tảng', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('785698e9-e76b-40a8-89fa-37fb4f7f090a', 'a3692669-b304-40c2-a999-50695e5fedb6', 'Đại học Công nghệ Thông tin - ĐHQG TP.HCM', 'Kỹ thuật phần mềm', '2020-09-01', '2024-06-30', 3.60, 'Tốt nghiệp loại Khá/Giỏi'),
    ('b7434818-d17c-4aa5-8848-ca11123a2cd0', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'Rikkei Academy', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('6314aeba-7464-47e2-9736-bf312301091a', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'Đại học Khoa học Tự nhiên TP.HCM', 'Khoa học máy tính', '2020-09-01', '2024-06-30', 3.20, 'Tốt nghiệp loại Khá/Giỏi'),
    ('e999fcca-07b3-4797-8d0d-479cec6b20e8', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'Rikkei Academy', 'Kỹ sư Điện toán Đám mây & DevOps', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('d3d7a832-d1a7-4779-a3ba-9a34415aa311', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'Đại học FPT', 'Hệ thống thông tin', '2020-09-01', '2024-06-30', 3.70, 'Tốt nghiệp loại Khá/Giỏi'),
    ('98c24533-cb88-4c13-85da-80fbb1f05a11', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'Rikkei Academy', 'Lập trình Golang & Microservices Hiệu năng cao', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('1713b83d-f51d-4aa6-b2f4-d7b2744275d9', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'Đại học Giao thông Vận tải', 'An toàn thông tin', '2020-09-01', '2024-06-30', 3.30, 'Tốt nghiệp loại Khá/Giỏi'),
    ('be1a0c35-ba3b-485b-92e1-5d7999a30802', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'Rikkei Academy', 'Lập trình Java Fullstack Chuyên sâu', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('43a4a7d5-a3da-4876-84f2-3fa7d0caf020', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'Đại học Bách Khoa Hà Nội', 'Trí tuệ nhân tạo', '2020-09-01', '2024-06-30', 3.80, 'Tốt nghiệp loại Khá/Giỏi'),
    ('ea7b2990-a09e-4e68-a3dd-f2f16a5cb47d', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'Rikkei Academy', 'Lập trình Web Frontend Chuyên nghiệp', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('e248a945-1630-41da-b972-e7c3c83cd7fd', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'Đại học Công nghệ - ĐHQGHN', 'Công nghệ thông tin', '2020-09-01', '2024-06-30', 3.40, 'Tốt nghiệp loại Khá/Giỏi'),
    ('2179cae5-314a-4bd6-8022-537ad03915e8', '0539425d-c9ea-42ad-a526-af16615ee51e', 'Rikkei Academy', 'Đào tạo Kỹ sư Phần mềm Toàn diện', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('c17d7c0d-5389-495c-9342-be18a24cb585', '0539425d-c9ea-42ad-a526-af16615ee51e', 'Học viện Công nghệ Bưu chính Viễn thông', 'Kỹ thuật phần mềm', '2020-09-01', '2024-06-30', 3.00, 'Tốt nghiệp loại Khá/Giỏi'),
    ('ad76835b-35af-46dc-b1f1-9eb89e362cd5', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'Rikkei Academy', 'Kỹ sư Dữ liệu & AI Khởi tạo', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('81b31d4f-e652-40f3-9331-353f298842a2', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'Đại học Bách Khoa Đà Nẵng', 'Khoa học máy tính', '2020-09-01', '2024-06-30', 3.50, 'Tốt nghiệp loại Khá/Giỏi'),
    ('f8a4a770-ed87-48a2-a0ef-8cdebd42f541', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'Rikkei Academy', 'Lập trình Di động Đa nền tảng', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('9e5c1c91-0545-41c4-b004-1efbeeb967f8', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'Đại học Công nghệ Thông tin - ĐHQG TP.HCM', 'Hệ thống thông tin', '2020-09-01', '2024-06-30', 3.10, 'Tốt nghiệp loại Khá/Giỏi'),
    ('8b1522b9-cf9b-46ca-8854-30d615a0c6f8', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'Rikkei Academy', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('e16c235e-f506-4dca-9b4b-f6b6fd1f086d', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'Đại học Khoa học Tự nhiên TP.HCM', 'An toàn thông tin', '2020-09-01', '2024-06-30', 3.60, 'Tốt nghiệp loại Khá/Giỏi'),
    ('f3547045-a0ab-4c1a-9366-48af4ca2d27b', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'Rikkei Academy', 'Kỹ sư Điện toán Đám mây & DevOps', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('3330b114-9afb-4e27-ac51-ef8c130e5168', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'Đại học FPT', 'Trí tuệ nhân tạo', '2020-09-01', '2024-06-30', 3.20, 'Tốt nghiệp loại Khá/Giỏi'),
    ('2185e29e-5565-4d8c-ac58-904d81b37cd0', 'be569c29-d7e0-482e-a485-654f2511098e', 'Rikkei Academy', 'Lập trình Golang & Microservices Hiệu năng cao', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('233c8ecd-7a8a-41c9-9f90-c627abec12bd', 'be569c29-d7e0-482e-a485-654f2511098e', 'Đại học Giao thông Vận tải', 'Công nghệ thông tin', '2020-09-01', '2024-06-30', 3.70, 'Tốt nghiệp loại Khá/Giỏi'),
    ('77cd1842-7a71-40f2-b5b9-348c74c0b907', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'Rikkei Academy', 'Lập trình Java Fullstack Chuyên sâu', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('cff6c205-0ff6-4bf7-bf6f-ec6528da4f39', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'Đại học Bách Khoa Hà Nội', 'Kỹ thuật phần mềm', '2020-09-01', '2024-06-30', 3.30, 'Tốt nghiệp loại Khá/Giỏi'),
    ('5137e14c-4ed4-483a-a83b-8ff028345ac7', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'Rikkei Academy', 'Lập trình Web Frontend Chuyên nghiệp', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('0187f228-d557-4184-9334-c75d20de6270', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'Đại học Công nghệ - ĐHQGHN', 'Khoa học máy tính', '2020-09-01', '2024-06-30', 3.80, 'Tốt nghiệp loại Khá/Giỏi'),
    ('5be3fdab-a7c0-4cd6-9ec4-74758f4ec7b1', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'Rikkei Academy', 'Đào tạo Kỹ sư Phần mềm Toàn diện', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('e28b5971-4204-42a7-b163-138dbc7b6de2', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'Học viện Công nghệ Bưu chính Viễn thông', 'Hệ thống thông tin', '2020-09-01', '2024-06-30', 3.40, 'Tốt nghiệp loại Khá/Giỏi'),
    ('62d268a9-ddb1-4a16-a8fa-d7892f91676c', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'Rikkei Academy', 'Kỹ sư Dữ liệu & AI Khởi tạo', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('833b9178-f403-40f0-b6e1-313d24c58234', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'Đại học Bách Khoa Đà Nẵng', 'An toàn thông tin', '2020-09-01', '2024-06-30', 3.00, 'Tốt nghiệp loại Khá/Giỏi'),
    ('73c615c5-5f98-43dd-a84a-cef24533f310', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'Rikkei Academy', 'Lập trình Di động Đa nền tảng', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('76509435-d06d-4893-ab74-e207ebef571c', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'Đại học Công nghệ Thông tin - ĐHQG TP.HCM', 'Trí tuệ nhân tạo', '2020-09-01', '2024-06-30', 3.50, 'Tốt nghiệp loại Khá/Giỏi'),
    ('093ed576-4746-4775-86c3-c23552053e4e', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'Rikkei Academy', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('503b87c3-feb6-4395-b00c-12ca571b4b33', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'Đại học Khoa học Tự nhiên TP.HCM', 'Công nghệ thông tin', '2020-09-01', '2024-06-30', 3.10, 'Tốt nghiệp loại Khá/Giỏi'),
    ('d881f31e-2a1d-4aea-a50b-8506be42270e', '98da37df-6ea3-439a-a76b-356a87e3c39b', 'Rikkei Academy', 'Kỹ sư Điện toán Đám mây & DevOps', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('5fc8297a-453b-40bf-9260-85d749835ed9', '55c98170-fe5f-49bf-af88-812dc97231fa', 'Rikkei Academy', 'Lập trình Golang & Microservices Hiệu năng cao', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('fb26fb13-ec73-475b-af8a-7cad35bc9893', 'a68f2877-ef24-461c-abbf-090bb2a7c579', 'Rikkei Academy', 'Lập trình Java Fullstack Chuyên sâu', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('83fdaa20-ecf8-427c-9279-5c4af5e86262', 'f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'Rikkei Academy', 'Lập trình Web Frontend Chuyên nghiệp', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('311678ba-4bf7-4483-a0c1-3815707fee31', '79518343-7d11-463f-a6ef-b199d83106da', 'Rikkei Academy', 'Đào tạo Kỹ sư Phần mềm Toàn diện', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('e11fe8d2-bdff-4e13-be54-b083ba59735c', 'f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'Rikkei Academy', 'Kỹ sư Dữ liệu & AI Khởi tạo', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('1b5deb31-805c-44ec-941d-558246d145c9', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'Rikkei Academy', 'Lập trình Di động Đa nền tảng', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('cf4679bd-7fa8-45d3-bd29-d6ac0105ca44', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'Rikkei Academy', 'Kiểm thử Phần mềm & Tự động hóa QA/QC', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('e9e5a20a-8431-445d-bbd2-8981c464efe2', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'Rikkei Academy', 'Kỹ sư Điện toán Đám mây & DevOps', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC'),
    ('b6d54d3a-25ca-4fbe-90ee-97f986f477da', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'Rikkei Academy', 'Lập trình Golang & Microservices Hiệu năng cao', '2026-01-15', '2026-09-30', 3.30, 'Hoàn thành xuất sắc đồ án tốt nghiệp & IOC')
ON CONFLICT (id) DO NOTHING;

-- 8. 28 Certificates
INSERT INTO certificates (id, user_id, name, issuer, issued_at, expires_at, file_url, file_type) VALUES
    ('66788b52-b642-4b69-b932-06036d0f4b9d', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'Oracle Certified Associate, Java SE 17', 'Oracle', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-001-1', 'PDF'),
    ('b9ecae27-ab7a-49b0-bb3e-af499e29955f', '797c5663-386b-4e96-9112-6d3e414b4449', 'AWS Certified Cloud Practitioner', 'Amazon Web Services', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-002-2', 'PDF'),
    ('82bdf435-67ae-43fd-b0a3-78f7af8f9570', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'Meta Front-End Developer Certificate', 'Coursera / Meta', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-003-3', 'PDF'),
    ('dd94733b-d112-4884-b7f2-f97ab23c4cc0', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'ISTQB Certified Tester Foundation Level', 'ISTQB', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-004-4', 'PDF'),
    ('4cc6668d-0872-4483-a2df-3121fc37b407', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'Docker Certified Associate', 'Mirantis / Docker', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-005-5', 'PDF'),
    ('fb404dc4-68a2-4cf2-93b2-8a6730d3f3a1', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'Google Data Analytics Professional', 'Google', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-006-6', 'PDF'),
    ('5944ad64-9c62-4161-8a84-246f5cd4cee7', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'JLPT N3 Japanese Language Proficiency', 'Japan Foundation', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-007-7', 'PDF'),
    ('35485cd0-d449-4941-aedf-2b22769d4d92', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'TOEIC 820 Certificate', 'IIG Vietnam', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-008-8', 'PDF'),
    ('524135cd-abc0-4054-a7a0-dc0dcc4dbe71', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'Oracle Certified Associate, Java SE 17', 'Oracle', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-009-9', 'PDF'),
    ('af692a31-c3d3-4a44-a4df-e2ffd34170f3', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'AWS Certified Cloud Practitioner', 'Amazon Web Services', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-010-10', 'PDF'),
    ('faab6074-ef92-45e7-b48c-dc4783b49371', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'Meta Front-End Developer Certificate', 'Coursera / Meta', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-011-11', 'PDF'),
    ('818db566-10d7-476a-b398-b1698d628f9e', '47687ff7-7211-405f-a081-230fad46f127', 'ISTQB Certified Tester Foundation Level', 'ISTQB', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-012-12', 'PDF'),
    ('39fb7e56-c5f8-42f0-ae6c-d099b749da84', 'a3692669-b304-40c2-a999-50695e5fedb6', 'Docker Certified Associate', 'Mirantis / Docker', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-013-13', 'PDF'),
    ('9dbed9b0-5f9b-44dd-8984-0065f7d71613', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'Google Data Analytics Professional', 'Google', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-014-14', 'PDF'),
    ('6fa3917b-3f29-40a2-a1e6-088e21f96e97', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'JLPT N3 Japanese Language Proficiency', 'Japan Foundation', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-015-15', 'PDF'),
    ('943b895b-1a61-44e7-b83d-b64b9024a720', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'TOEIC 820 Certificate', 'IIG Vietnam', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-016-16', 'PDF'),
    ('8ed4b342-1dfd-45b7-a1eb-f2e141393252', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'Oracle Certified Associate, Java SE 17', 'Oracle', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-017-17', 'PDF'),
    ('356c5103-bd39-481e-97ec-29388ea7a545', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'AWS Certified Cloud Practitioner', 'Amazon Web Services', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-018-18', 'PDF'),
    ('3b247a1b-9e9b-404b-a560-b4eacd43222a', '0539425d-c9ea-42ad-a526-af16615ee51e', 'Meta Front-End Developer Certificate', 'Coursera / Meta', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-019-19', 'PDF'),
    ('0bf1e7c5-d456-4099-9ab6-5362ee9f8f80', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'ISTQB Certified Tester Foundation Level', 'ISTQB', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-020-20', 'PDF'),
    ('66b35019-e290-4892-902c-c93a6d1b3103', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'Docker Certified Associate', 'Mirantis / Docker', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-021-21', 'PDF'),
    ('2024a111-71a1-4548-b999-4d92fb6c62c6', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'Google Data Analytics Professional', 'Google', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-022-22', 'PDF'),
    ('67d0679f-cafa-47ef-921c-f27e9e4c4745', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'JLPT N3 Japanese Language Proficiency', 'Japan Foundation', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-023-23', 'PDF'),
    ('adb4c70b-8569-41ce-a408-9ec9f24d172e', 'be569c29-d7e0-482e-a485-654f2511098e', 'TOEIC 820 Certificate', 'IIG Vietnam', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-024-24', 'PDF'),
    ('8a562cae-4ca8-4b8a-b369-eab9a6697bbc', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'Oracle Certified Associate, Java SE 17', 'Oracle', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-025-25', 'PDF'),
    ('6eca07ab-f0a3-4205-a80a-1516c6cffde0', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'AWS Certified Cloud Practitioner', 'Amazon Web Services', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-026-26', 'PDF'),
    ('95172db5-a696-4023-8a2b-c957d673d015', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'Meta Front-End Developer Certificate', 'Coursera / Meta', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-027-27', 'PDF'),
    ('683bd563-6fba-4bbd-b6b5-68946a81239a', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'ISTQB Certified Tester Foundation Level', 'ISTQB', '2026-06-15', '2029-06-15', 'https://credly.com/badges/std-028-28', 'PDF')
ON CONFLICT (id) DO NOTHING;

-- 9. 36 Internships & 72 Internship Tasks
INSERT INTO internships (id, user_id, batch_id, batch_name, group_name, topic_name, mentor_email, start_date, end_date, final_score, synced_at) VALUES
    ('e49e8c4c-a356-4111-b954-0caab792f7f3', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 1', 'Dự án thực tế Java Backend Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 7.80, NOW() - interval '0 days'),
    ('3c1d059b-568e-4fbc-a26f-19954ff67232', '797c5663-386b-4e96-9112-6d3e414b4449', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 2', 'Dự án thực tế Frontend React Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.10, NOW() - interval '1 days'),
    ('e4bd9065-2282-4301-b0f0-a13eaaf68a7b', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 3', 'Dự án thực tế Fullstack Software Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.40, NOW() - interval '2 days'),
    ('d2e977fb-4f1c-41be-95f4-736bc33aa2d4', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 4', 'Dự án thực tế AI & Data Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.70, NOW() - interval '3 days'),
    ('d305bf5a-a244-4d5c-9829-dd5b045c6cac', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 5', 'Dự án thực tế Mobile App Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.00, NOW() - interval '4 days'),
    ('c8aaa916-d1b2-43e4-873b-6d86728ce237', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 6', 'Dự án thực tế QA Automation Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.30, NOW() - interval '5 days'),
    ('f118c664-5c87-4851-ba79-459f5bbf827b', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 1', 'Dự án thực tế DevOps & Cloud Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.60, NOW() - interval '6 days'),
    ('e6b6aab6-310a-42e5-9e70-7c0ca0d266e3', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 2', 'Dự án thực tế Golang Backend Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 7.90, NOW() - interval '7 days'),
    ('79ab9d7a-c51c-4ed5-bc81-0273e9aa098f', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 3', 'Dự án thực tế Java Backend Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.20, NOW() - interval '8 days'),
    ('60e1276d-3cb2-41f4-b0d6-e4278695cced', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 4', 'Dự án thực tế Frontend React Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.50, NOW() - interval '9 days'),
    ('e6606b9b-8eab-45dd-898f-6587953843e2', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 5', 'Dự án thực tế Fullstack Software Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.80, NOW() - interval '0 days'),
    ('9effbba0-c8a7-4b73-ad04-6851bf8af282', '47687ff7-7211-405f-a081-230fad46f127', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 6', 'Dự án thực tế AI & Data Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.10, NOW() - interval '1 days'),
    ('7933c904-6637-4995-b46b-2c9a81339755', 'a3692669-b304-40c2-a999-50695e5fedb6', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 1', 'Dự án thực tế Mobile App Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.40, NOW() - interval '2 days'),
    ('7999db57-b27b-4beb-b596-70c1552f3164', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 2', 'Dự án thực tế QA Automation Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.70, NOW() - interval '3 days'),
    ('e828e036-ca81-4404-b0aa-ae8f7ce955dd', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 3', 'Dự án thực tế DevOps & Cloud Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.00, NOW() - interval '4 days'),
    ('d31cfd5a-4014-4dd0-b1f4-57026894954c', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 4', 'Dự án thực tế Golang Backend Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.30, NOW() - interval '5 days'),
    ('07b4c0d0-25a1-4e95-8ee9-71881037fa29', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 5', 'Dự án thực tế Java Backend Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.60, NOW() - interval '6 days'),
    ('7ee2be9f-b2df-466c-89db-c8a88deafad4', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 6', 'Dự án thực tế Frontend React Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.90, NOW() - interval '7 days'),
    ('26659865-c301-434b-92e2-6c91d5841c99', '0539425d-c9ea-42ad-a526-af16615ee51e', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 1', 'Dự án thực tế Fullstack Software Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.20, NOW() - interval '8 days'),
    ('2b1f3e07-3161-4a2a-826c-23835137d8bd', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 2', 'Dự án thực tế AI & Data Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.50, NOW() - interval '9 days'),
    ('17cd46b0-21f8-4942-bbe7-900936e9d4fd', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 3', 'Dự án thực tế Mobile App Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 7.80, NOW() - interval '0 days'),
    ('fd36a5d9-9fdf-454b-9ad3-28da8110360d', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 4', 'Dự án thực tế QA Automation Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.10, NOW() - interval '1 days'),
    ('3c8d8a2a-7e95-4452-931e-9cd89c80a9ef', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 5', 'Dự án thực tế DevOps & Cloud Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.40, NOW() - interval '2 days'),
    ('d857d8dc-1df3-4dcb-bad9-1df9219a8472', 'be569c29-d7e0-482e-a485-654f2511098e', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 6', 'Dự án thực tế Golang Backend Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.70, NOW() - interval '3 days'),
    ('e375d1c7-e7ce-4eca-94e0-500f3c640dcc', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 1', 'Dự án thực tế Java Backend Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.00, NOW() - interval '4 days'),
    ('cf2b9398-1d16-46bd-975d-8b4f22cf54ed', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 2', 'Dự án thực tế Frontend React Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.30, NOW() - interval '5 days'),
    ('189904e7-b911-44be-b78b-001fda7f3002', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 3', 'Dự án thực tế Fullstack Software Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.60, NOW() - interval '6 days'),
    ('534af4d7-714e-47f4-b61e-690d4d4150bc', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 4', 'Dự án thực tế AI & Data Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 7.90, NOW() - interval '7 days'),
    ('149a947a-11da-42f2-b90f-a51f5a898150', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 5', 'Dự án thực tế Mobile App Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.20, NOW() - interval '8 days'),
    ('22207664-f66e-4e2f-87f3-33998a70c9a7', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 6', 'Dự án thực tế QA Automation Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.50, NOW() - interval '9 days'),
    ('93e7d8bb-8eec-487d-99ac-c098c43e22bb', '98da37df-6ea3-439a-a76b-356a87e3c39b', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 1', 'Dự án thực tế DevOps & Cloud Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.80, NOW() - interval '0 days'),
    ('efe1f69e-6bb3-4fe8-b3e0-01221a2bb0c3', '55c98170-fe5f-49bf-af88-812dc97231fa', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 2', 'Dự án thực tế Golang Backend Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.10, NOW() - interval '1 days'),
    ('4c8fea2c-0110-4acc-9ed7-61ef25f1f2f3', 'a68f2877-ef24-461c-abbf-090bb2a7c579', 'IOC-2026-B1', 'Đợt thực tập IOC Q1/2026', 'Nhóm 3', 'Dự án thực tế Java Backend Developer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.40, NOW() - interval '2 days'),
    ('6c1dca25-0fb1-4725-8fad-2f7ecad68f58', 'f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'IOC-2026-B2', 'Đợt thực tập IOC Q2/2026', 'Nhóm 4', 'Dự án thực tế Frontend React Developer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 9.70, NOW() - interval '3 days'),
    ('2383a7e4-278c-4b84-8625-db2f8ca039b0', '79518343-7d11-463f-a6ef-b199d83106da', 'IOC-2026-B3', 'Đợt thực tập IOC Q3/2026', 'Nhóm 5', 'Dự án thực tế Fullstack Software Engineer - Rikkei Jobs', 'mentor1@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.00, NOW() - interval '4 days'),
    ('9c763073-a9e0-4839-802e-334137a14b32', 'f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'IOC-2026-B4', 'Đợt thực tập IOC Q4/2026', 'Nhóm 6', 'Dự án thực tế AI & Data Engineer - Rikkei Jobs', 'mentor2@rikkeijobs.test', '2026-07-01', '2026-09-30', 8.30, NOW() - interval '5 days')
ON CONFLICT (user_id, batch_id) DO NOTHING;

INSERT INTO internship_tasks (id, internship_id, title, accepted_score, accepted_at) VALUES
    ('95cdc293-a105-4379-bc70-76b7d8250c0b', 'e49e8c4c-a356-4111-b954-0caab792f7f3', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 80.00, NOW() - interval '25 days'),
    ('3360c71a-63b7-4e71-bbda-45a5442b4590', 'e49e8c4c-a356-4111-b954-0caab792f7f3', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 78.00, NOW() - interval '15 days'),
    ('285b62ee-109b-4bf4-bfac-0cfe2ae25cae', '3c1d059b-568e-4fbc-a26f-19954ff67232', 'Phân tích & thiết kế kiến trúc module REACT', 81.00, NOW() - interval '25 days'),
    ('c69fbe10-b5c0-4f50-ad0c-4d72020bd270', '3c1d059b-568e-4fbc-a26f-19954ff67232', 'Triển khai tính năng & viết Unit Test cho TYPESCRIPT', 81.00, NOW() - interval '15 days'),
    ('1bea4869-7bd9-466c-bf0b-3811246b6efe', 'e4bd9065-2282-4301-b0f0-a13eaaf68a7b', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 82.00, NOW() - interval '25 days'),
    ('57a886e7-92ba-4bd6-8e4f-5e858ba3e5e4', 'e4bd9065-2282-4301-b0f0-a13eaaf68a7b', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 84.00, NOW() - interval '15 days'),
    ('37b5c12e-21c1-4253-8302-9388f333467a', 'd2e977fb-4f1c-41be-95f4-736bc33aa2d4', 'Phân tích & thiết kế kiến trúc module PYTHON', 83.00, NOW() - interval '25 days'),
    ('8a62286e-c8b3-4eba-a50f-3a843b5be307', 'd2e977fb-4f1c-41be-95f4-736bc33aa2d4', 'Triển khai tính năng & viết Unit Test cho MACHINE_LEARNING', 87.00, NOW() - interval '15 days'),
    ('ba609408-9669-4da4-81c0-773b35749cbe', 'd305bf5a-a244-4d5c-9829-dd5b045c6cac', 'Phân tích & thiết kế kiến trúc module FLUTTER', 84.00, NOW() - interval '25 days'),
    ('8f9a54c7-aee2-4944-884c-0ed3e838aa2f', 'd305bf5a-a244-4d5c-9829-dd5b045c6cac', 'Triển khai tính năng & viết Unit Test cho REACT_NATIVE', 90.00, NOW() - interval '15 days'),
    ('416269a9-2f65-492a-8921-1b66e8dceea7', 'c8aaa916-d1b2-43e4-873b-6d86728ce237', 'Phân tích & thiết kế kiến trúc module TESTING', 85.00, NOW() - interval '25 days'),
    ('03ecb8c9-30aa-4bb0-86d6-4ce8298451b4', 'c8aaa916-d1b2-43e4-873b-6d86728ce237', 'Triển khai tính năng & viết Unit Test cho SELENIUM', 93.00, NOW() - interval '15 days'),
    ('bcdd355b-0a3d-4604-887f-4ee79bbad91b', 'f118c664-5c87-4851-ba79-459f5bbf827b', 'Phân tích & thiết kế kiến trúc module DOCKER', 86.00, NOW() - interval '25 days'),
    ('9ab5c756-13f4-4033-a4eb-1643f67e6a9d', 'f118c664-5c87-4851-ba79-459f5bbf827b', 'Triển khai tính năng & viết Unit Test cho KUBERNETES', 96.00, NOW() - interval '15 days'),
    ('00fda0f7-4132-499b-baef-61f7e734407e', 'e6b6aab6-310a-42e5-9e70-7c0ca0d266e3', 'Phân tích & thiết kế kiến trúc module GOLANG', 87.00, NOW() - interval '25 days'),
    ('a21cf1ae-0049-41ff-b65f-3b8520edd464', 'e6b6aab6-310a-42e5-9e70-7c0ca0d266e3', 'Triển khai tính năng & viết Unit Test cho POSTGRESQL', 79.00, NOW() - interval '15 days'),
    ('8347771c-b3ff-4f26-9bd8-6e3cafb154ac', '79ab9d7a-c51c-4ed5-bc81-0273e9aa098f', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 88.00, NOW() - interval '25 days'),
    ('27e4e551-b082-4e63-8e9c-55292755f212', '79ab9d7a-c51c-4ed5-bc81-0273e9aa098f', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 82.00, NOW() - interval '15 days'),
    ('b4254022-01db-4aad-b8c4-5062a38d02e9', '60e1276d-3cb2-41f4-b0d6-e4278695cced', 'Phân tích & thiết kế kiến trúc module REACT', 89.00, NOW() - interval '25 days'),
    ('eb4ec7bc-681d-44d1-940c-827ccdfd5256', '60e1276d-3cb2-41f4-b0d6-e4278695cced', 'Triển khai tính năng & viết Unit Test cho TYPESCRIPT', 85.00, NOW() - interval '15 days'),
    ('96467652-f792-4c1c-bcaf-806bea2d9806', 'e6606b9b-8eab-45dd-898f-6587953843e2', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 90.00, NOW() - interval '25 days'),
    ('5df179e4-4b2f-43df-ab52-6308bea19c83', 'e6606b9b-8eab-45dd-898f-6587953843e2', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 88.00, NOW() - interval '15 days'),
    ('a371105e-bf9b-4907-b363-9d0e868b1314', '9effbba0-c8a7-4b73-ad04-6851bf8af282', 'Phân tích & thiết kế kiến trúc module PYTHON', 91.00, NOW() - interval '25 days'),
    ('57bd6d5d-3040-49ff-a459-dd5bd5f49955', '9effbba0-c8a7-4b73-ad04-6851bf8af282', 'Triển khai tính năng & viết Unit Test cho MACHINE_LEARNING', 91.00, NOW() - interval '15 days'),
    ('772ddea9-c5fe-4dff-97c6-8a8fd0f6c101', '7933c904-6637-4995-b46b-2c9a81339755', 'Phân tích & thiết kế kiến trúc module FLUTTER', 92.00, NOW() - interval '25 days'),
    ('7553d433-c989-4033-b61b-e091c5da8ba2', '7933c904-6637-4995-b46b-2c9a81339755', 'Triển khai tính năng & viết Unit Test cho REACT_NATIVE', 94.00, NOW() - interval '15 days'),
    ('30df3287-3d94-4b34-a995-efa7976bd825', '7999db57-b27b-4beb-b596-70c1552f3164', 'Phân tích & thiết kế kiến trúc module TESTING', 93.00, NOW() - interval '25 days'),
    ('e078a309-4b0e-467f-b4f6-a959db07a5e0', '7999db57-b27b-4beb-b596-70c1552f3164', 'Triển khai tính năng & viết Unit Test cho SELENIUM', 97.00, NOW() - interval '15 days'),
    ('f5803a2d-704b-48b8-bb96-bdf22a06473f', 'e828e036-ca81-4404-b0aa-ae8f7ce955dd', 'Phân tích & thiết kế kiến trúc module DOCKER', 94.00, NOW() - interval '25 days'),
    ('0cd286e3-a18d-47aa-8a50-11b4dcc0bd82', 'e828e036-ca81-4404-b0aa-ae8f7ce955dd', 'Triển khai tính năng & viết Unit Test cho KUBERNETES', 80.00, NOW() - interval '15 days'),
    ('ebc0cad4-8900-4001-8e92-4ac1bdda7c1e', 'd31cfd5a-4014-4dd0-b1f4-57026894954c', 'Phân tích & thiết kế kiến trúc module GOLANG', 95.00, NOW() - interval '25 days'),
    ('7bc500a1-0181-48e2-930e-e72fd78a59a5', 'd31cfd5a-4014-4dd0-b1f4-57026894954c', 'Triển khai tính năng & viết Unit Test cho POSTGRESQL', 83.00, NOW() - interval '15 days'),
    ('c3ef3851-a25c-4676-90a0-48e408d0e07f', '07b4c0d0-25a1-4e95-8ee9-71881037fa29', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 96.00, NOW() - interval '25 days'),
    ('2548de24-d467-43fe-91b3-ed4fcc4fc491', '07b4c0d0-25a1-4e95-8ee9-71881037fa29', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 86.00, NOW() - interval '15 days'),
    ('e115add5-022f-48b5-b23a-35c46300f7d7', '7ee2be9f-b2df-466c-89db-c8a88deafad4', 'Phân tích & thiết kế kiến trúc module REACT', 97.00, NOW() - interval '25 days'),
    ('d60e8f32-a63d-4ac9-849d-3b743fcd5904', '7ee2be9f-b2df-466c-89db-c8a88deafad4', 'Triển khai tính năng & viết Unit Test cho TYPESCRIPT', 89.00, NOW() - interval '15 days'),
    ('5744df3d-cc1b-4b81-92dd-ac1ef770aef8', '26659865-c301-434b-92e2-6c91d5841c99', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 80.00, NOW() - interval '25 days'),
    ('c184f537-0a60-4ba5-8065-f0e3fa03a4a3', '26659865-c301-434b-92e2-6c91d5841c99', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 92.00, NOW() - interval '15 days'),
    ('9f3d15c8-34e2-4110-b70d-7c9a0fe9fe58', '2b1f3e07-3161-4a2a-826c-23835137d8bd', 'Phân tích & thiết kế kiến trúc module PYTHON', 81.00, NOW() - interval '25 days'),
    ('3ba62c33-88c6-4d25-be44-9db492bdc161', '2b1f3e07-3161-4a2a-826c-23835137d8bd', 'Triển khai tính năng & viết Unit Test cho MACHINE_LEARNING', 95.00, NOW() - interval '15 days'),
    ('3f121523-21a2-40cd-9285-540b6d3f1889', '17cd46b0-21f8-4942-bbe7-900936e9d4fd', 'Phân tích & thiết kế kiến trúc module FLUTTER', 82.00, NOW() - interval '25 days'),
    ('227059b0-00bc-41d1-962a-5206134dbeed', '17cd46b0-21f8-4942-bbe7-900936e9d4fd', 'Triển khai tính năng & viết Unit Test cho REACT_NATIVE', 78.00, NOW() - interval '15 days'),
    ('146cc508-ab50-4334-8bfa-08808d2a72c8', 'fd36a5d9-9fdf-454b-9ad3-28da8110360d', 'Phân tích & thiết kế kiến trúc module TESTING', 83.00, NOW() - interval '25 days'),
    ('83c7dd28-9af3-4c96-b05b-41442b084eb2', 'fd36a5d9-9fdf-454b-9ad3-28da8110360d', 'Triển khai tính năng & viết Unit Test cho SELENIUM', 81.00, NOW() - interval '15 days'),
    ('ade2de03-fb49-4ab6-9bfe-0df75c9bd668', '3c8d8a2a-7e95-4452-931e-9cd89c80a9ef', 'Phân tích & thiết kế kiến trúc module DOCKER', 84.00, NOW() - interval '25 days'),
    ('605a1c34-f173-4d07-8522-5c991134d03b', '3c8d8a2a-7e95-4452-931e-9cd89c80a9ef', 'Triển khai tính năng & viết Unit Test cho KUBERNETES', 84.00, NOW() - interval '15 days'),
    ('ce888c29-39d4-4e85-b5df-97750a7f972c', 'd857d8dc-1df3-4dcb-bad9-1df9219a8472', 'Phân tích & thiết kế kiến trúc module GOLANG', 85.00, NOW() - interval '25 days'),
    ('db706d57-9320-4f61-b067-21e938a05998', 'd857d8dc-1df3-4dcb-bad9-1df9219a8472', 'Triển khai tính năng & viết Unit Test cho POSTGRESQL', 87.00, NOW() - interval '15 days'),
    ('faeb5115-c1ec-4f64-8d11-b275fc5f7425', 'e375d1c7-e7ce-4eca-94e0-500f3c640dcc', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 86.00, NOW() - interval '25 days'),
    ('d1ae72aa-594a-4fda-9261-5f744c72d2ad', 'e375d1c7-e7ce-4eca-94e0-500f3c640dcc', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 90.00, NOW() - interval '15 days'),
    ('8d0d9ad5-250a-4631-9722-5a2958770639', 'cf2b9398-1d16-46bd-975d-8b4f22cf54ed', 'Phân tích & thiết kế kiến trúc module REACT', 87.00, NOW() - interval '25 days'),
    ('4856c76d-e7f5-405a-a609-95bffc2c6f5a', 'cf2b9398-1d16-46bd-975d-8b4f22cf54ed', 'Triển khai tính năng & viết Unit Test cho TYPESCRIPT', 93.00, NOW() - interval '15 days'),
    ('13152521-9fa1-4a79-bf52-bb65b8c21acf', '189904e7-b911-44be-b78b-001fda7f3002', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 88.00, NOW() - interval '25 days'),
    ('a3a0d8e1-7a93-4865-92a7-f7167e811cd5', '189904e7-b911-44be-b78b-001fda7f3002', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 96.00, NOW() - interval '15 days'),
    ('a3d1431d-8544-42bc-ac5c-d7ee0f5d5a6c', '534af4d7-714e-47f4-b61e-690d4d4150bc', 'Phân tích & thiết kế kiến trúc module PYTHON', 89.00, NOW() - interval '25 days'),
    ('8dca7abd-5454-455a-8f3b-4328f3cd2f76', '534af4d7-714e-47f4-b61e-690d4d4150bc', 'Triển khai tính năng & viết Unit Test cho MACHINE_LEARNING', 79.00, NOW() - interval '15 days'),
    ('e5385b15-3e16-49e8-ab9f-67a449d56ae1', '149a947a-11da-42f2-b90f-a51f5a898150', 'Phân tích & thiết kế kiến trúc module FLUTTER', 90.00, NOW() - interval '25 days'),
    ('3524ceb1-1f4c-4423-ba72-8ac7aa4132d1', '149a947a-11da-42f2-b90f-a51f5a898150', 'Triển khai tính năng & viết Unit Test cho REACT_NATIVE', 82.00, NOW() - interval '15 days'),
    ('c8e2fd21-80c4-4ce5-87cd-0a70acfcbf90', '22207664-f66e-4e2f-87f3-33998a70c9a7', 'Phân tích & thiết kế kiến trúc module TESTING', 91.00, NOW() - interval '25 days'),
    ('a0cc1acf-0aef-482c-944e-cec48bb680f0', '22207664-f66e-4e2f-87f3-33998a70c9a7', 'Triển khai tính năng & viết Unit Test cho SELENIUM', 85.00, NOW() - interval '15 days'),
    ('a9620451-393b-4202-acf6-7d025b396bc2', '93e7d8bb-8eec-487d-99ac-c098c43e22bb', 'Phân tích & thiết kế kiến trúc module DOCKER', 92.00, NOW() - interval '25 days'),
    ('18d501dc-78e4-452a-a9e1-7fc448573055', '93e7d8bb-8eec-487d-99ac-c098c43e22bb', 'Triển khai tính năng & viết Unit Test cho KUBERNETES', 88.00, NOW() - interval '15 days'),
    ('3b66e76a-dbf6-4f94-9238-fd22ccd75704', 'efe1f69e-6bb3-4fe8-b3e0-01221a2bb0c3', 'Phân tích & thiết kế kiến trúc module GOLANG', 93.00, NOW() - interval '25 days'),
    ('cde4a402-59fb-4e62-8e34-2e0e5249d4a4', 'efe1f69e-6bb3-4fe8-b3e0-01221a2bb0c3', 'Triển khai tính năng & viết Unit Test cho POSTGRESQL', 91.00, NOW() - interval '15 days'),
    ('b32d6e99-5d1e-4264-8954-1cd534fb4a31', '4c8fea2c-0110-4acc-9ed7-61ef25f1f2f3', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 94.00, NOW() - interval '25 days'),
    ('e55beb8c-82ec-4625-bf62-4f60c677e8ec', '4c8fea2c-0110-4acc-9ed7-61ef25f1f2f3', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 94.00, NOW() - interval '15 days'),
    ('7f25e594-f16e-48f0-9b42-ae652ab8efdc', '6c1dca25-0fb1-4725-8fad-2f7ecad68f58', 'Phân tích & thiết kế kiến trúc module REACT', 95.00, NOW() - interval '25 days'),
    ('76772c11-fa2b-4d1f-9b37-09b04065e29b', '6c1dca25-0fb1-4725-8fad-2f7ecad68f58', 'Triển khai tính năng & viết Unit Test cho TYPESCRIPT', 97.00, NOW() - interval '15 days'),
    ('d6e8ee6a-a83a-4c30-a1b4-8be40aabd64a', '2383a7e4-278c-4b84-8625-db2f8ca039b0', 'Phân tích & thiết kế kiến trúc module JAVA_CORE', 96.00, NOW() - interval '25 days'),
    ('6befe6d2-d1f5-40b9-86e0-deb2c05c70ea', '2383a7e4-278c-4b84-8625-db2f8ca039b0', 'Triển khai tính năng & viết Unit Test cho SPRING_BOOT', 80.00, NOW() - interval '15 days'),
    ('99c3ca79-2212-4f8f-9f83-43334068071e', '9c763073-a9e0-4839-802e-334137a14b32', 'Phân tích & thiết kế kiến trúc module PYTHON', 97.00, NOW() - interval '25 days'),
    ('1acb1594-2b21-41fd-96fe-9734e49726d8', '9c763073-a9e0-4839-802e-334137a14b32', 'Triển khai tính năng & viết Unit Test cho MACHINE_LEARNING', 83.00, NOW() - interval '15 days')
ON CONFLICT (internship_id, title) DO NOTHING;

-- 10. 40 Portfolio Projects
INSERT INTO portfolio_projects (id, user_id, source, source_ref, name, role, created_at) VALUES
    ('7b68ec4a-f44f-4cc2-818a-a479c36464ea', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'IOC', 'PRJ-STD-001', 'Hệ thống Java Backend Developer Capstone #1', 'Java Backend Developer', NOW() - interval '15 days'),
    ('51752e96-23d3-4d95-8ca5-b9a047bee997', '797c5663-386b-4e96-9112-6d3e414b4449', 'IOC', 'PRJ-STD-002', 'Hệ thống Frontend React Developer Capstone #2', 'Frontend React Developer', NOW() - interval '14 days'),
    ('891974f3-a645-4d2b-9e84-7937d3af06ab', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'IOC', 'PRJ-STD-003', 'Hệ thống Fullstack Software Engineer Capstone #3', 'Fullstack Software Engineer', NOW() - interval '13 days'),
    ('ec56499c-4ec7-476d-b358-50153c63001d', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'IOC', 'PRJ-STD-004', 'Hệ thống AI & Data Engineer Capstone #4', 'AI & Data Engineer', NOW() - interval '12 days'),
    ('cd73a6c9-f371-474a-a5d7-7dc35bb4c653', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'IOC', 'PRJ-STD-005', 'Hệ thống Mobile App Developer Capstone #5', 'Mobile App Developer', NOW() - interval '11 days'),
    ('95142b1b-dddb-49d4-b0e3-7d9014dfee55', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'IOC', 'PRJ-STD-006', 'Hệ thống QA Automation Engineer Capstone #6', 'QA Automation Engineer', NOW() - interval '10 days'),
    ('e0a0862e-193a-4d13-a9db-89a1ebe24ede', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'IOC', 'PRJ-STD-007', 'Hệ thống DevOps & Cloud Engineer Capstone #7', 'DevOps & Cloud Engineer', NOW() - interval '9 days'),
    ('2bdbae28-dae8-4710-8cef-1e1ec6cded5c', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'IOC', 'PRJ-STD-008', 'Hệ thống Golang Backend Developer Capstone #8', 'Golang Backend Developer', NOW() - interval '8 days'),
    ('3c283976-7457-4f62-b29b-bdb8e7f5f64f', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'IOC', 'PRJ-STD-009', 'Hệ thống Java Backend Developer Capstone #9', 'Java Backend Developer', NOW() - interval '7 days'),
    ('c9d2e738-737d-4b28-bcb1-76fe92ea97d6', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'IOC', 'PRJ-STD-010', 'Hệ thống Frontend React Developer Capstone #10', 'Frontend React Developer', NOW() - interval '6 days'),
    ('11e3b8eb-417f-4942-bddc-8cb605fb3c3b', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'IOC', 'PRJ-STD-011', 'Hệ thống Fullstack Software Engineer Capstone #11', 'Fullstack Software Engineer', NOW() - interval '15 days'),
    ('95a37e81-9535-4f35-b754-75e1ed851dc2', '47687ff7-7211-405f-a081-230fad46f127', 'IOC', 'PRJ-STD-012', 'Hệ thống AI & Data Engineer Capstone #12', 'AI & Data Engineer', NOW() - interval '14 days'),
    ('a412f67f-b843-4d84-889d-d7ee2f0fa176', 'a3692669-b304-40c2-a999-50695e5fedb6', 'IOC', 'PRJ-STD-013', 'Hệ thống Mobile App Developer Capstone #13', 'Mobile App Developer', NOW() - interval '13 days'),
    ('de0ebb87-69e5-4630-8992-854c44303be0', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'IOC', 'PRJ-STD-014', 'Hệ thống QA Automation Engineer Capstone #14', 'QA Automation Engineer', NOW() - interval '12 days'),
    ('02c8bcc3-e83b-41f6-9a38-72c2222b863c', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'IOC', 'PRJ-STD-015', 'Hệ thống DevOps & Cloud Engineer Capstone #15', 'DevOps & Cloud Engineer', NOW() - interval '11 days'),
    ('f9ea1ca7-751f-4ef6-830c-468dab58c047', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'IOC', 'PRJ-STD-016', 'Hệ thống Golang Backend Developer Capstone #16', 'Golang Backend Developer', NOW() - interval '10 days'),
    ('4f89f9fb-a065-4181-b0c8-8a9b388aaa81', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'IOC', 'PRJ-STD-017', 'Hệ thống Java Backend Developer Capstone #17', 'Java Backend Developer', NOW() - interval '9 days'),
    ('75a23960-fec7-4aa8-9a2c-f8246025de89', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'IOC', 'PRJ-STD-018', 'Hệ thống Frontend React Developer Capstone #18', 'Frontend React Developer', NOW() - interval '8 days'),
    ('70179323-8d87-46b8-855e-e2a276d2ff26', '0539425d-c9ea-42ad-a526-af16615ee51e', 'IOC', 'PRJ-STD-019', 'Hệ thống Fullstack Software Engineer Capstone #19', 'Fullstack Software Engineer', NOW() - interval '7 days'),
    ('9c91f687-66a9-4a83-ae1b-e28774ea44ca', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'IOC', 'PRJ-STD-020', 'Hệ thống AI & Data Engineer Capstone #20', 'AI & Data Engineer', NOW() - interval '6 days'),
    ('4fa07bbb-86aa-4e73-b400-1997ae3ddec5', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'IOC', 'PRJ-STD-021', 'Hệ thống Mobile App Developer Capstone #21', 'Mobile App Developer', NOW() - interval '15 days'),
    ('2320297b-ac25-4210-aab7-f4a6365fab52', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'IOC', 'PRJ-STD-022', 'Hệ thống QA Automation Engineer Capstone #22', 'QA Automation Engineer', NOW() - interval '14 days'),
    ('4b6660b3-354e-4002-888e-1f3c11e9f258', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'IOC', 'PRJ-STD-023', 'Hệ thống DevOps & Cloud Engineer Capstone #23', 'DevOps & Cloud Engineer', NOW() - interval '13 days'),
    ('f5af9c66-a794-4785-943c-29d286c5d71c', 'be569c29-d7e0-482e-a485-654f2511098e', 'IOC', 'PRJ-STD-024', 'Hệ thống Golang Backend Developer Capstone #24', 'Golang Backend Developer', NOW() - interval '12 days'),
    ('8d1356f0-8bf4-4fe2-934b-50776fea7cdb', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'IOC', 'PRJ-STD-025', 'Hệ thống Java Backend Developer Capstone #25', 'Java Backend Developer', NOW() - interval '11 days'),
    ('fbff4fb9-9b39-484b-816e-3ceede1969dc', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'IOC', 'PRJ-STD-026', 'Hệ thống Frontend React Developer Capstone #26', 'Frontend React Developer', NOW() - interval '10 days'),
    ('f29888c1-f749-4d71-b995-6594b61047d8', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'IOC', 'PRJ-STD-027', 'Hệ thống Fullstack Software Engineer Capstone #27', 'Fullstack Software Engineer', NOW() - interval '9 days'),
    ('64e54853-b2c3-4fa5-a7e2-97e07393ae2b', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'IOC', 'PRJ-STD-028', 'Hệ thống AI & Data Engineer Capstone #28', 'AI & Data Engineer', NOW() - interval '8 days'),
    ('f4b3292d-d8ed-467b-81ea-eb4133852f3a', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'IOC', 'PRJ-STD-029', 'Hệ thống Mobile App Developer Capstone #29', 'Mobile App Developer', NOW() - interval '7 days'),
    ('2b9379c5-a27e-48ae-ac13-88e0dd63a5b9', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'IOC', 'PRJ-STD-030', 'Hệ thống QA Automation Engineer Capstone #30', 'QA Automation Engineer', NOW() - interval '6 days'),
    ('3190c1f5-9e23-4517-ad17-fa539fca6586', '98da37df-6ea3-439a-a76b-356a87e3c39b', 'IOC', 'PRJ-STD-031', 'Hệ thống DevOps & Cloud Engineer Capstone #31', 'DevOps & Cloud Engineer', NOW() - interval '15 days'),
    ('a5f37ccb-3389-48ce-8b89-bf19a4e5795f', '55c98170-fe5f-49bf-af88-812dc97231fa', 'IOC', 'PRJ-STD-032', 'Hệ thống Golang Backend Developer Capstone #32', 'Golang Backend Developer', NOW() - interval '14 days'),
    ('9b2505b4-450f-4995-b940-b7d2b7088e07', 'a68f2877-ef24-461c-abbf-090bb2a7c579', 'IOC', 'PRJ-STD-033', 'Hệ thống Java Backend Developer Capstone #33', 'Java Backend Developer', NOW() - interval '13 days'),
    ('886569d2-579c-4c51-b91e-082584bcaba6', 'f79a2b3d-98dc-4b54-aaa7-e00cd4ab7913', 'IOC', 'PRJ-STD-034', 'Hệ thống Frontend React Developer Capstone #34', 'Frontend React Developer', NOW() - interval '12 days'),
    ('aff71e15-c919-4b36-b3b5-d42e9a066706', '79518343-7d11-463f-a6ef-b199d83106da', 'IOC', 'PRJ-STD-035', 'Hệ thống Fullstack Software Engineer Capstone #35', 'Fullstack Software Engineer', NOW() - interval '11 days'),
    ('7ab064b3-7326-475a-af5f-6bf006e71495', 'f0307b7e-fad9-4a3e-a842-24dfdebb2c8e', 'IOC', 'PRJ-STD-036', 'Hệ thống AI & Data Engineer Capstone #36', 'AI & Data Engineer', NOW() - interval '10 days'),
    ('08ec9f21-9063-42a7-82c8-5fe89edda1b8', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'IOC', 'PRJ-STD-037', 'Hệ thống Mobile App Developer Capstone #37', 'Mobile App Developer', NOW() - interval '9 days'),
    ('7280b78f-a7ca-4d17-9ce6-8069e4f95db9', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'IOC', 'PRJ-STD-038', 'Hệ thống QA Automation Engineer Capstone #38', 'QA Automation Engineer', NOW() - interval '8 days'),
    ('f2cee4b4-297e-4242-a279-fa8ba9ca20cf', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'IOC', 'PRJ-STD-039', 'Hệ thống DevOps & Cloud Engineer Capstone #39', 'DevOps & Cloud Engineer', NOW() - interval '7 days'),
    ('4a04bfbc-dd92-41e8-8316-a409cbb1c9ec', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'IOC', 'PRJ-STD-040', 'Hệ thống Golang Backend Developer Capstone #40', 'Golang Backend Developer', NOW() - interval '6 days')
ON CONFLICT (user_id, source, source_ref) DO NOTHING;

-- 11. 63 Profile Reviews
INSERT INTO profile_reviews (id, user_id, action, reason, actor_id, created_at) VALUES
    ('1ff60a5f-78e8-4fbf-848d-f12c914cb5f7', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', 'ed854c07-f3eb-48f1-a186-4e7135f54645', NOW() - interval '12 days'),
    ('ea67833e-e456-4513-9695-77daffe8d3f8', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('0ff09814-9ea3-46ee-84f5-23ef0a0afd94', '797c5663-386b-4e96-9112-6d3e414b4449', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '797c5663-386b-4e96-9112-6d3e414b4449', NOW() - interval '12 days'),
    ('18bcc55b-43a7-4abf-b22b-b1c524517e5b', '797c5663-386b-4e96-9112-6d3e414b4449', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('1edc2cc7-b0c4-4518-bce2-4f5aad27108d', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', NOW() - interval '12 days'),
    ('d5655b89-b1d4-4cf6-88e6-3b8d0b4ffeae', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('eaae5b40-042a-41c8-af36-12c696f63652', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', 'f848319f-9e6e-4815-a697-2fe2400fd32f', NOW() - interval '12 days'),
    ('f0a4d5b2-1287-4b0b-ae24-852865aa0e7f', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('87f45dc3-148b-4f63-89f0-3939071d572e', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '6257a31f-e618-4ec1-ad25-67574b41a04e', NOW() - interval '12 days'),
    ('1c7420d4-fd6a-47b8-9f98-45340163aba7', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('14ca3dee-b24c-4852-b1b4-9e428fb8d572', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', 'c633fa6f-51e7-4257-a13b-9bc051acab55', NOW() - interval '12 days'),
    ('a6f24bbe-372f-4439-8c3f-8ec64963dfae', 'c633fa6f-51e7-4257-a13b-9bc051acab55', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('b7fa421a-711f-4bd7-8ee5-da63ebe9f6c0', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', NOW() - interval '12 days'),
    ('1539c639-ec27-402d-8da6-6ac8c08b7ee6', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('99d76f3a-bd23-4570-8ea6-085a5aa1b51e', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '7d26abe3-98c9-4af8-a904-e57f81783d54', NOW() - interval '12 days'),
    ('3cd23243-0c89-45bc-bc16-13f21c562933', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('1a9940e4-07b6-45a3-8cb1-29dc48c0993d', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '6f7d791c-8ef0-4404-ab53-5871eb562621', NOW() - interval '12 days'),
    ('c80e53fe-8207-4582-b029-d952bcd8521c', '6f7d791c-8ef0-4404-ab53-5871eb562621', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('a822f4ec-4915-4335-bad5-3971764cef92', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '1c1cae0c-2691-4876-a05e-e1c133a1f013', NOW() - interval '12 days'),
    ('1eb51217-33be-488e-9899-edf6921035af', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('2bd1a2a9-2896-4a6d-abaa-8ca7db055590', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '84e1f7fb-48da-480c-ab2a-799f6d931982', NOW() - interval '12 days'),
    ('d981f968-f7d0-475c-bd42-2799fb00faea', '84e1f7fb-48da-480c-ab2a-799f6d931982', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('4084a3fe-59c6-476d-9e11-714eb6d9f754', '47687ff7-7211-405f-a081-230fad46f127', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '47687ff7-7211-405f-a081-230fad46f127', NOW() - interval '12 days'),
    ('331aa9b8-5e64-4ac8-ab41-b989ef2589f4', '47687ff7-7211-405f-a081-230fad46f127', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('f6b7dead-32e0-40de-80b4-4d62899316d2', 'a3692669-b304-40c2-a999-50695e5fedb6', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', 'a3692669-b304-40c2-a999-50695e5fedb6', NOW() - interval '12 days'),
    ('c7fdc9ab-fe6a-4c39-8163-af32e88acb51', 'a3692669-b304-40c2-a999-50695e5fedb6', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('dab03e3f-5c60-414e-9f15-e7d23523ad0e', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', NOW() - interval '12 days'),
    ('45aee4bb-61cd-47a4-8904-8c42723abef3', 'f0c71f68-3609-42b6-a61f-e677da5ac4e5', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('2226486a-2c7d-4284-9ea5-398b687fff6c', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', NOW() - interval '12 days'),
    ('81371bd9-c3fc-4b0b-ac5f-41dc197bfddc', '988e0870-4ce5-472d-a17d-44c17fa0f9a1', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('4e69d795-0994-4ab9-9ec0-8d9791e218b9', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '56de20bd-ad10-4cd8-a732-7d41b40b6734', NOW() - interval '12 days'),
    ('abf2f6c4-4b07-4e73-acc4-59c8b4093125', '56de20bd-ad10-4cd8-a732-7d41b40b6734', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('05a3f01c-67b8-4045-a5b4-1e59576e478c', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', NOW() - interval '12 days'),
    ('3f8056bf-fcd9-4cdb-8679-af4c42a8e0dd', '7b23aa92-148f-4b72-ab21-5b9f69e2b159', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('e00cd940-d2b8-42b0-b012-59bb0c01f2f7', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '984682cd-5097-4e07-aea4-7f6e423a80d5', NOW() - interval '12 days'),
    ('6e2c6e5f-878f-4383-b9fe-c6b9fcaad5a9', '984682cd-5097-4e07-aea4-7f6e423a80d5', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('35b175cd-7f60-410c-9cdd-72a97d7eb5ed', '0539425d-c9ea-42ad-a526-af16615ee51e', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '0539425d-c9ea-42ad-a526-af16615ee51e', NOW() - interval '12 days'),
    ('56c235a5-be8b-4809-805d-5b73e500fcb0', '0539425d-c9ea-42ad-a526-af16615ee51e', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('4ea5c6bc-129f-4e47-b8f7-43ae6c03dffd', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '4b20ea51-eba8-4087-a312-b142beefc5b7', NOW() - interval '12 days'),
    ('7390ca73-aa73-486a-a2dd-836b48880237', '4b20ea51-eba8-4087-a312-b142beefc5b7', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('dac2ec8e-1002-40aa-ab8d-42b70999d2e4', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', NOW() - interval '12 days'),
    ('ea8c98cd-da6e-4d27-a92b-790c69506762', '0ae6c4c0-3ee7-4148-a529-49e38af22bb9', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('98d6e537-d427-4205-b127-e0a8a3544496', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', NOW() - interval '12 days'),
    ('3c90f015-8dd4-43ab-b85b-ad6cc99fdb78', '550df6cc-fd53-40e6-a44e-ad0d09db70fd', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('60fb8f8b-6a2b-4369-b571-39421809e882', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '315a14b5-f83c-42bc-a038-39cf8340bf3a', NOW() - interval '12 days'),
    ('ef7fe0c4-0768-419b-b32d-3512995722d3', '315a14b5-f83c-42bc-a038-39cf8340bf3a', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('aecbd7d4-99f8-4904-9c83-62813910d0a8', 'be569c29-d7e0-482e-a485-654f2511098e', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', 'be569c29-d7e0-482e-a485-654f2511098e', NOW() - interval '12 days'),
    ('e9c0016a-4cf2-4ad2-8d4f-724d565cda10', 'be569c29-d7e0-482e-a485-654f2511098e', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days'),
    ('a3416185-1dd1-4fc2-824a-22fa58968760', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', NOW() - interval '12 days'),
    ('0f1c5c99-0f1e-4208-8c36-c8b026230326', '85763110-0099-4a4c-a7fc-fb5ebbcc3ae9', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('13a4ec8e-7dde-492e-9b8e-1d3fa072bf16', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', 'SUBMIT', 'Đề nghị duyệt hồ sơ công khai', '33393f21-cf38-4f15-a2f3-6c75660dcb7f', NOW() - interval '2 days'),
    ('793b4dd3-33e5-4f92-8f3f-9b9f418b183e', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', 'SUBMIT', 'Đề nghị duyệt hồ sơ công khai', '03f675fd-aaf0-46f9-ab0b-d51bbc2ff494', NOW() - interval '2 days'),
    ('49dba366-5eb9-43ec-ac1f-b90ca7b9dfd3', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', 'SUBMIT', 'Đề nghị duyệt hồ sơ công khai', 'e4d6bd22-1eda-4998-a875-ed3bdd7c0b3a', NOW() - interval '2 days'),
    ('8f8b84e5-eb1c-478e-bc72-b01cd0d11a65', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', 'SUBMIT', 'Đề nghị duyệt hồ sơ công khai', '26dc3569-5b76-4c65-aaf9-eafcc3fd2412', NOW() - interval '2 days'),
    ('d09eeca4-2bc1-4bd0-a389-20e2fcc1dd5d', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', 'SUBMIT', 'Đề nghị duyệt hồ sơ công khai', '5e9cf1e1-4eb4-48ca-ab5c-49344462a6b0', NOW() - interval '2 days'),
    ('8c02dde5-5b2a-4a4c-b4a2-84db2d7c57fc', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'SUBMIT', 'Gửi duyệt hồ sơ', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', NOW() - interval '5 days'),
    ('5e5ecc7b-3440-4335-af27-46c65d9c269d', 'e3674d01-28c5-4ffb-a190-3ae044bf71ba', 'REJECT', 'Vui lòng bổ sung mô tả dự án và số điện thoại liên hệ hợp lệ', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '3 days'),
    ('41b9369d-dc81-4624-a8f3-fdaf0ce6329a', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'SUBMIT', 'Gửi duyệt hồ sơ', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', NOW() - interval '5 days'),
    ('5fa1cc7b-63a1-459d-a19f-843124514dfb', '754f9f7b-c58b-4ad4-a758-a70a8ba18fe5', 'REJECT', 'Vui lòng bổ sung mô tả dự án và số điện thoại liên hệ hợp lệ', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '3 days'),
    ('3a36d78e-aecb-402e-a517-6382562d36b9', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', NOW() - interval '12 days'),
    ('127ae2f6-d2b5-47d8-97f7-89e461873d83', '172c2f01-2008-4e41-a7cb-12a83c6fd75f', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', 'febb9201-6c38-4ee4-a293-4144ef2c6142', NOW() - interval '10 days'),
    ('124e0605-9b8b-4e6d-8ba9-de751c6f81a7', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'SUBMIT', 'Gửi hồ sơ công khai tìm việc', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', NOW() - interval '12 days'),
    ('8b8537ff-4f06-4d25-a80c-d4ac8b485736', '1a56c767-f6f9-4bd7-aced-b8edca9dffbb', 'APPROVE', 'Hồ sơ đầy đủ thông tin và minh chứng xác thực', '11543763-075b-4fac-a197-c106523d1b1a', NOW() - interval '10 days')
ON CONFLICT DO NOTHING;
