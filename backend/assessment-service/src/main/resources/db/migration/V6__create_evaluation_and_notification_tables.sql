
-- =====================================================
-- EVALUATION DATABASE
-- DATABASE: POSTGRESQL
-- MODULE: MENTOR - CANDIDATE EVALUATION
-- =====================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- =====================================================
-- 1. BẢNG MẪU ĐÁNH GIÁ
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_templates (
                                                    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255) NOT NULL,
    description TEXT,
    context VARCHAR(20) NOT NULL
    CHECK (context IN ('INTERNSHIP', 'INTERVIEW')),
    version INT NOT NULL DEFAULT 1,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(name, context, version)
    );

-- =====================================================
-- 2. BẢNG TIÊU CHÍ ĐÁNH GIÁ
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_criteria (
                                                   id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id UUID NOT NULL
    REFERENCES evaluation_templates(id) ON DELETE CASCADE,
    skill_id UUID,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    category VARCHAR(50) DEFAULT 'TECHNICAL',
    weight NUMERIC(5,2) NOT NULL DEFAULT 1.0,
    max_score INT NOT NULL DEFAULT 100,
    required BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (weight > 0),
    CHECK (max_score > 0)
    );

-- =====================================================
-- 3. BẢNG PHÂN CÔNG MENTOR
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_assignments (
                                                      id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    candidate_id UUID NOT NULL,
    mentor_id UUID NOT NULL,
    template_id UUID NOT NULL
    REFERENCES evaluation_templates(id),
    context VARCHAR(20) NOT NULL
    CHECK (context IN ('INTERNSHIP', 'INTERVIEW')),
    batch_id UUID,
    interview_round_id UUID,
    due_date TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
    CHECK (status IN (
           'PENDING',
           'IN_PROGRESS',
           'COMPLETED',
           'CANCELLED'
                     )),
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

-- =====================================================
-- 4. BẢNG PHIẾU ĐÁNH GIÁ
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluations (
                                           id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    assignment_id UUID
    REFERENCES evaluation_assignments(id),
    template_id UUID NOT NULL
    REFERENCES evaluation_templates(id),
    user_id UUID NOT NULL,
    mentor_id UUID NOT NULL,
    context VARCHAR(20) NOT NULL
    CHECK (context IN ('INTERNSHIP', 'INTERVIEW')),
    batch_id UUID,
    interview_round_id UUID,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT'
    CHECK (status IN ('DRAFT', 'SUBMITTED')),
    overall_score NUMERIC(5,2),
    overall_comment TEXT,
    submitted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (
              overall_score IS NULL
              OR overall_score BETWEEN 0 AND 100
          ),
    CHECK (
(status = 'DRAFT' AND submitted_at IS NULL)
    OR
(status = 'SUBMITTED' AND submitted_at IS NOT NULL)
    )
    );

-- =====================================================
-- 5. BẢNG ĐIỂM CHI TIẾT
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_scores (
                                                 evaluation_id UUID NOT NULL
                                                 REFERENCES evaluations(id) ON DELETE CASCADE,
    criterion_id UUID NOT NULL
    REFERENCES evaluation_criteria(id),
    score INT NOT NULL CHECK (score BETWEEN 0 AND 100),
    comment TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (evaluation_id, criterion_id)
    );

-- =====================================================
-- 6. BẢNG FILE MINH CHỨNG
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_attachments (
                                                      id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evaluation_id UUID NOT NULL
    REFERENCES evaluations(id) ON DELETE CASCADE,
    uploaded_by UUID NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_url TEXT NOT NULL,
    file_type VARCHAR(100),
    file_size BIGINT,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

-- =====================================================
-- 7. BẢNG LỊCH SỬ ĐÁNH GIÁ
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_history (
                                                  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evaluation_id UUID NOT NULL
    REFERENCES evaluations(id) ON DELETE CASCADE,
    actor_id UUID NOT NULL,
    action VARCHAR(50) NOT NULL
    CHECK (action IN (
           'CREATED',
           'UPDATED',
           'SUBMITTED',
           'REOPENED',
           'CANCELLED'
                     )),
    old_value JSONB,
    new_value JSONB,
    description TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

-- =====================================================
-- 8. BẢNG PHẢN HỒI CỦA CANDIDATE
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_feedback (
                                                   id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evaluation_id UUID NOT NULL
    REFERENCES evaluations(id) ON DELETE CASCADE,
    candidate_id UUID NOT NULL,
    rating INT CHECK (rating BETWEEN 1 AND 5),
    comment TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(evaluation_id, candidate_id)
    );

-- =====================================================
-- 9. BẢNG KHIẾU NẠI KẾT QUẢ ĐÁNH GIÁ
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_appeals (
                                                  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evaluation_id UUID NOT NULL
    REFERENCES evaluations(id),
    candidate_id UUID NOT NULL,
    reason TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
    CHECK (status IN (
           'PENDING',
           'APPROVED',
           'REJECTED'
                     )),
    reviewed_by UUID,
    review_comment TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reviewed_at TIMESTAMPTZ
    );

-- =====================================================
-- 10. BẢNG THÔNG BÁO
-- =====================================================

CREATE TABLE IF NOT EXISTS notifications (
                                             id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    title VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    notification_type VARCHAR(50),
    reference_id UUID,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

-- =====================================================
-- 11. BẢNG CÀI ĐẶT THÔNG BÁO
-- =====================================================

CREATE TABLE IF NOT EXISTS notification_preferences (
                                                        id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE,
    email_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    system_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    evaluation_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    reminder_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

-- =====================================================
-- 12. BẢNG NHẮC NHỞ ĐÁNH GIÁ
-- =====================================================

CREATE TABLE IF NOT EXISTS evaluation_reminders (
                                                    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    assignment_id UUID NOT NULL
    REFERENCES evaluation_assignments(id) ON DELETE CASCADE,
    mentor_id UUID NOT NULL,
    reminder_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
    CHECK (status IN (
           'PENDING',
           'SENT',
           'CANCELLED'
                     )),
    sent_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );

-- =====================================================
-- PHẦN II: INSERT DỮ LIỆU MẪU
-- =====================================================

-- =====================================================
-- 13. INSERT MẪU ĐÁNH GIÁ
-- =====================================================

INSERT INTO evaluation_templates (
    id, name, description, context, version, active
)
VALUES
    (
        '11111111-1111-1111-1111-111111111111',
        'Java Backend - Thực tập',
        'Đánh giá năng lực Java Backend của thực tập sinh',
        'INTERNSHIP', 1, TRUE
    ),
    (
        '11111111-1111-1111-1111-111111111112',
        'Frontend Developer - Thực tập',
        'Đánh giá năng lực Frontend Developer',
        'INTERNSHIP', 1, TRUE
    ),
    (
        '11111111-1111-1111-1111-111111111113',
        'Backend Developer - Phỏng vấn',
        'Đánh giá ứng viên Backend qua phỏng vấn',
        'INTERVIEW', 1, TRUE
    ),
    (
        '11111111-1111-1111-1111-111111111114',
        'Frontend Developer - Phỏng vấn',
        'Đánh giá ứng viên Frontend qua phỏng vấn',
        'INTERVIEW', 1, TRUE
    )
    ON CONFLICT DO NOTHING;

-- =====================================================
-- 14. INSERT TIÊU CHÍ ĐÁNH GIÁ
-- =====================================================

INSERT INTO evaluation_criteria (
    id, template_id, name, description,
    category, weight, max_score, required, display_order
)
VALUES

-- JAVA BACKEND INTERNSHIP
(
    '22222222-2222-2222-2222-222222222221',
    '11111111-1111-1111-1111-111111111111',
    'Java Core', 'Kiến thức nền tảng Java',
    'TECHNICAL', 1.0, 100, TRUE, 1
),
(
    '22222222-2222-2222-2222-222222222222',
    '11111111-1111-1111-1111-111111111111',
    'Spring Boot', 'Khả năng xây dựng REST API',
    'TECHNICAL', 1.5, 100, TRUE, 2
),
(
    '22222222-2222-2222-2222-222222222223',
    '11111111-1111-1111-1111-111111111111',
    'SQL', 'Thiết kế và truy vấn Database',
    'TECHNICAL', 1.0, 100, TRUE, 3
),
(
    '22222222-2222-2222-2222-222222222224',
    '11111111-1111-1111-1111-111111111111',
    'Communication', 'Kỹ năng giao tiếp',
    'SOFT_SKILL', 0.8, 100, TRUE, 4
),
(
    '22222222-2222-2222-2222-222222222225',
    '11111111-1111-1111-1111-111111111111',
    'Teamwork', 'Khả năng làm việc nhóm',
    'SOFT_SKILL', 0.8, 100, TRUE, 5
),

-- FRONTEND INTERNSHIP
(
    '22222222-2222-2222-2222-222222222226',
    '11111111-1111-1111-1111-111111111112',
    'HTML CSS', 'Kiến thức HTML và CSS',
    'TECHNICAL', 1.0, 100, TRUE, 1
),
(
    '22222222-2222-2222-2222-222222222227',
    '11111111-1111-1111-1111-111111111112',
    'JavaScript', 'Khả năng lập trình JavaScript',
    'TECHNICAL', 1.5, 100, TRUE, 2
),
(
    '22222222-2222-2222-2222-222222222228',
    '11111111-1111-1111-1111-111111111112',
    'ReactJS', 'Khả năng xây dựng ứng dụng React',
    'TECHNICAL', 1.5, 100, TRUE, 3
),
(
    '22222222-2222-2222-2222-222222222229',
    '11111111-1111-1111-1111-111111111112',
    'Responsive Design', 'Thiết kế giao diện responsive',
    'TECHNICAL', 1.0, 100, TRUE, 4
),

-- BACKEND INTERVIEW
(
    '22222222-2222-2222-2222-222222222230',
    '11111111-1111-1111-1111-111111111113',
    'Problem Solving', 'Khả năng giải quyết vấn đề',
    'TECHNICAL', 1.5, 100, TRUE, 1
),
(
    '22222222-2222-2222-2222-222222222231',
    '11111111-1111-1111-1111-111111111113',
    'System Design', 'Kiến thức thiết kế hệ thống',
    'TECHNICAL', 1.5, 100, TRUE, 2
),
(
    '22222222-2222-2222-2222-222222222232',
    '11111111-1111-1111-1111-111111111113',
    'Database', 'Kiến thức cơ sở dữ liệu',
    'TECHNICAL', 1.0, 100, TRUE, 3
),

-- FRONTEND INTERVIEW
(
    '22222222-2222-2222-2222-222222222233',
    '11111111-1111-1111-1111-111111111114',
    'JavaScript Advanced', 'Kiến thức JavaScript nâng cao',
    'TECHNICAL', 1.5, 100, TRUE, 1
),
(
    '22222222-2222-2222-2222-222222222234',
    '11111111-1111-1111-1111-111111111114',
    'React Architecture', 'Kiến thức kiến trúc React',
    'TECHNICAL', 1.5, 100, TRUE, 2
),
(
    '22222222-2222-2222-2222-222222222235',
    '11111111-1111-1111-1111-111111111114',
    'UI UX', 'Khả năng thiết kế giao diện',
    'TECHNICAL', 1.0, 100, TRUE, 3
)
    ON CONFLICT DO NOTHING;

-- =====================================================
-- 15. INSERT PHÂN CÔNG MENTOR
-- =====================================================

-- Thay candidate_id và mentor_id bằng UUID thực tế
-- trong database của dự án trước khi chạy.

-- =====================================================
-- 16. INSERT PHIẾU ĐÁNH GIÁ
-- =====================================================

-- Thêm phiếu đánh giá sau khi có Candidate và Mentor thực tế.

-- =====================================================
-- 17. INSERT ĐIỂM ĐÁNH GIÁ
-- =====================================================

-- Điểm sẽ được thêm sau khi tạo phiếu đánh giá.

-- =====================================================
-- 18. INSERT FILE MINH CHỨNG
-- =====================================================

-- File minh chứng được thêm khi người dùng upload.

-- =====================================================
-- 19. INSERT LỊCH SỬ ĐÁNH GIÁ
-- =====================================================

-- Lịch sử được tạo tự động khi có thao tác đánh giá.

-- =====================================================
-- 20. INSERT PHẢN HỒI
-- =====================================================

-- Candidate gửi phản hồi sau khi xem kết quả.

-- =====================================================
-- 21. INSERT KHIẾU NẠI
-- =====================================================

-- Candidate tạo khi cần khiếu nại kết quả.

-- =====================================================
-- 22. INSERT THÔNG BÁO MẪU
-- =====================================================

-- Thay UUID bằng ID người nhận có thật.

-- =====================================================
-- 23. INSERT CÀI ĐẶT THÔNG BÁO
-- =====================================================

-- Được tạo khi người dùng thiết lập tài khoản.

-- =====================================================
-- 24. INSERT NHẮC NHỞ ĐÁNH GIÁ
-- =====================================================

-- Được tạo khi Mentor được phân công đánh giá.

-- =====================================================
-- END OF EVALUATION DATABASE
-- =====================================================
