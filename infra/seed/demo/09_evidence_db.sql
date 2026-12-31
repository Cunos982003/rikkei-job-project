-- =============================================================================
-- DEMO SEED 09: evidence_db (4 evidence_reports, 3 violation_reports,
-- 4 intern_complaints + 8 intern_complaint_histories). Data-only.
-- =============================================================================

-- 4 evidence_reports (đủ OPEN, FORWARDED_TO_MENTOR, RESOLVED, REJECTED)
INSERT INTO evidence_reports (
    id, version, evidence_id, user_id, reporter_id, reason, status, handled_by,
    created_at, resolved_at, resolution_note, target_type, target_label,
    assigned_mentor_id, assigned_mentor_email, forwarded_by, forwarded_at, admin_note
) VALUES
    ('99000001-0000-4000-8000-000000000001', 0, '45000001-0000-4000-8000-000000000009', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'ed854c07-f3eb-48f1-a186-4e7135f54645',
     'Điểm thi khảo thí môn SQL thực tế trên cổng khảo thí là 85 điểm, hiện hiển thị 82 điểm.', 'OPEN', NULL,
     TIMESTAMPTZ '2026-12-29 10:00:00+07', NULL, NULL, 'SKILL_EVIDENCE', 'Thi khảo thí SQL (EXAM-DB-2026)',
     NULL, NULL, NULL, NULL, NULL),
    ('99000001-0000-4000-8000-000000000002', 0, '45000001-0000-4000-8000-000000000040', '6f7d791c-8ef0-4404-ab53-5871eb562621', '6f7d791c-8ef0-4404-ab53-5871eb562621',
     'Nhờ kiểm tra lại điểm quy đổi bài thi Java Core đợt 11/2026.', 'FORWARDED_TO_MENTOR', 'febb9201-6c38-4ee4-a293-4144ef2c6142',
     TIMESTAMPTZ '2026-12-26 09:00:00+07', NULL, NULL, 'SKILL_EVIDENCE', 'Thi khảo thí Java Core (EXAM-JV-2026)',
     '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'mentor1@rikkeijobs.test', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-27 10:00:00+07', 'Chuyển Mentor phụ trách xác minh bảng điểm gốc.'),
    ('99000001-0000-4000-8000-000000000003', 0, '45000001-0000-4000-8000-000000000020', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7',
     'Trạng thái xác thực bằng chứng Spring Boot chưa cập nhật sau khi chốt điểm.', 'RESOLVED', '7f07e166-c18f-41c0-9e4c-083c62812272',
     TIMESTAMPTZ '2026-12-10 09:00:00+07', TIMESTAMPTZ '2026-12-11 10:30:00+07', 'Đã đối chiếu biên bản khảo thí và bật verified=true.', 'SKILL_EVIDENCE', 'Thi khảo thí Spring Boot (EXAM-SB-2026)',
     NULL, NULL, NULL, NULL, NULL),
    ('99000001-0000-4000-8000-000000000004', 0, '45000001-0000-4000-8000-000000000030', '6257a31f-e618-4ec1-ad25-67574b41a04e', '6257a31f-e618-4ec1-ad25-67574b41a04e',
     'Đề nghị nâng điểm thi TypeScript từ 82 lên 90.', 'REJECTED', 'febb9201-6c38-4ee4-a293-4144ef2c6142',
     TIMESTAMPTZ '2026-12-14 09:00:00+07', TIMESTAMPTZ '2026-12-15 15:00:00+07', 'Điểm 82 khớp 100% dữ liệu gốc từ cổng Khảo thí.', 'SKILL_EVIDENCE', 'Thi khảo thí TypeScript (EXAM-TS-2026)',
     NULL, NULL, NULL, NULL, NULL)
ON CONFLICT (id) DO NOTHING;

-- 3 violation_reports (đủ OPEN, RESOLVED, DISMISSED)
INSERT INTO violation_reports (
    id, version, target_type, target_id, target_label, reporter_id, category, reason,
    status, resolution_note, handled_by, created_at, resolved_at
) VALUES
    ('99000002-0000-4000-8000-000000000001', 0, 'JOB_POSTING', 'd0000000-0000-4000-8000-000000000007', 'Mobile React Native Developer', '7d26abe3-98c9-4af8-a904-e57f81783d54', 'MISLEADING_INFO',
     'Mức phụ cấp thực tế khác với khoảng lương ghi trên tin tuyển dụng.', 'OPEN', NULL, NULL, TIMESTAMPTZ '2026-12-28 16:00:00+07', NULL),
    ('99000002-0000-4000-8000-000000000002', 0, 'COMPANY', '66666666-6666-4666-8666-666666666666', 'CMC Global Innovation', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'POLICY_VIOLATION',
     'Doanh nghiệp yêu cầu đặt cọc thiết bị khi chưa ký hợp đồng chính thức.', 'RESOLVED', 'Đã tạm khóa doanh nghiệp và đóng toàn bộ tin tuyển dụng đang mở.', 'febb9201-6c38-4ee4-a293-4144ef2c6142', TIMESTAMPTZ '2026-12-17 09:00:00+07', TIMESTAMPTZ '2026-12-19 10:00:00+07'),
    ('99000002-0000-4000-8000-000000000003', 0, 'JOB_POSTING', 'd0000000-0000-4000-8000-000000000002', 'React Frontend Developer', '41c15f25-065b-4c8c-a3b6-ed4eab80c201', 'SPAM',
     'Nghi ngờ tin đăng trùng lặp.', 'DISMISSED', 'Tin hợp lệ, khác cấp độ và địa điểm làm việc.', '11543763-075b-4fac-a197-c106523d1b1a', TIMESTAMPTZ '2026-12-12 09:00:00+07', TIMESTAMPTZ '2026-12-12 15:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 4 intern_complaints (ASSIGNED_TO_MENTOR, PENDING_STAFF_REVIEW, REJECTED_BY_STAFF, EXECUTED)
INSERT INTO intern_complaints (
    id, version, job_id, job_title, company_id, company_name, ioc_batch_id, ioc_batch_name,
    hr_user_id, hr_name, violating_user_id, violating_user_name, violating_user_email,
    mentor_id, mentor_name, mentor_email, violation_type, confirmed_violation_type,
    title, description, evidence_note, status, revision_round,
    staff_reviewer_id, staff_review_note, staff_reviewed_at,
    proposed_action, mentor_resolution_note, replacement_user_id, replacement_user_name, replacement_user_email, mentor_responded_at,
    staff_approver_id, staff_rejection_reason, staff_suggestion, staff_approval_note, executed_at, execution_error,
    created_at, updated_at
) VALUES
    -- 1. candidate6 (Đang IOC-2026-B2) -> ASSIGNED_TO_MENTOR (chờ mentor1 xử lý live!)
    ('99000003-0000-4000-8000-000000000001', 0, 'd0000000-0000-4000-8000-000000000092', 'Thực tập IOC B2 — Backend / Fullstack',
     '11111111-1111-4111-8111-111111111111', 'Công ty Cổ phần Rikkeisoft', 'IOC-2026-B2', 'Đợt thực tập IOC Mùa Đông 2026',
     'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR Account One',
     'c633fa6f-51e7-4257-a13b-9bc051acab55', 'Đỗ Thị Hương', 'candidate6@rikkeijobs.test',
     '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'Phạm Minh Đức', 'mentor1@rikkeijobs.test',
     'POLICY_VIOLATION', NULL,
     'Trễ tiến độ sprint tuần 2 và thiếu báo cáo daily standup',
     'Thực tập sinh nghỉ 2 buổi họp sprint không báo trước trong tuần 2 của đợt IOC-2026-B2.',
     'Đính kèm nhật ký điểm danh sprint tuần 2.',
     'ASSIGNED_TO_MENTOR', 1,
     'febb9201-6c38-4ee4-a293-4144ef2c6142', 'Đã tiếp nhận và chuyển Mentor Phạm Minh Đức xác minh, đề xuất hướng xử lý.', TIMESTAMPTZ '2026-12-28 11:00:00+07',
     NULL, NULL, NULL, NULL, NULL, NULL,
     NULL, NULL, NULL, NULL, NULL, NULL,
     TIMESTAMPTZ '2026-12-27 14:00:00+07', TIMESTAMPTZ '2026-12-28 11:00:00+07'),

    -- 2. candidate1 (lịch sử demo) -> PENDING_STAFF_REVIEW (demo Staff duyệt tiếp nhận live!)
    ('99000003-0000-4000-8000-000000000002', 0, 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway',
     '11111111-1111-4111-8111-111111111111', 'Công ty Cổ phần Rikkeisoft', 'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026',
     'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR Account One',
     'ed854c07-f3eb-48f1-a186-4e7135f54645', 'Nguyễn Văn An', 'candidate1@rikkeijobs.test',
     '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'Phạm Minh Đức', 'mentor1@rikkeijobs.test',
     'POLICY_VIOLATION', NULL,
     'Nộp biên bản nghiệm thu trễ hạn 1 ngày (mẫu chờ duyệt)',
     'Bản ghi mẫu để trình diễn bước Staff tiếp nhận hoặc từ chối khiếu nại từ HR.',
     'Email trao đổi ngày 26/12.',
     'PENDING_STAFF_REVIEW', 0,
     NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL,
     NULL, NULL, NULL, NULL, NULL, NULL,
     TIMESTAMPTZ '2026-12-29 16:00:00+07', TIMESTAMPTZ '2026-12-29 16:00:00+07'),

    -- 3. candidate4 -> REJECTED_BY_STAFF
    ('99000003-0000-4000-8000-000000000003', 0, 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway',
     '11111111-1111-4111-8111-111111111111', 'Công ty Cổ phần Rikkeisoft', 'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026',
     'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR Account One',
     'f848319f-9e6e-4815-a697-2fe2400fd32f', 'Phạm Thu Dung', 'candidate4@rikkeijobs.test',
     '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'Phạm Minh Đức', 'mentor1@rikkeijobs.test',
     'POLICY_VIOLATION', NULL,
     'Báo cáo tiến độ không đều (chưa đủ căn cứ kỷ luật)',
     'Đề nghị xem xét thái độ làm việc.',
     NULL,
     'REJECTED_BY_STAFF', 0,
     '11543763-075b-4fac-a197-c106523d1b1a', 'Không đủ bằng chứng vi phạm quy chế; nhắc nhở nội bộ qua Mentor.', TIMESTAMPTZ '2026-11-22 10:00:00+07',
     NULL, NULL, NULL, NULL, NULL, NULL,
     NULL, NULL, NULL, NULL, NULL, NULL,
     TIMESTAMPTZ '2026-11-21 15:00:00+07', TIMESTAMPTZ '2026-11-22 10:00:00+07'),

    -- 4. candidate10 -> EXECUTED (khớp complaint_execution_logs & intern_disciplinary_restrictions ở job_db!)
    ('99000003-0000-4000-8000-000000000004', 0, 'd0000000-0000-4000-8000-000000000091', 'Thực tập IOC B1 — Java Banking Gateway',
     '11111111-1111-4111-8111-111111111111', 'Công ty Cổ phần Rikkeisoft', 'IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026',
     'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR Account One',
     '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'Ngô Mai Linh', 'candidate10@rikkeijobs.test',
     '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'Phạm Minh Đức', 'mentor1@rikkeijobs.test',
     'POLICY_VIOLATION', 'POLICY_VIOLATION',
     'Vắng mặt không phép nhiều buổi liên tiếp trong đợt IOC-2026-B1',
     'Thực tập sinh vắng 5 buổi liên tiếp không xin phép và không bàn giao công việc.',
     'Bảng điểm danh & log Slack.',
     'EXECUTED', 1,
     'febb9201-6c38-4ee4-a293-4144ef2c6142', 'Đủ bằng chứng vi phạm quy chế thực tập, chuyển Mentor đề xuất xử lý.', TIMESTAMPTZ '2026-11-26 10:00:00+07',
     'REMOVE_ONLY', 'Đề xuất rút thực tập sinh khỏi đợt IOC-2026-B1.', NULL, NULL, NULL, TIMESTAMPTZ '2026-11-27 14:00:00+07',
     'febb9201-6c38-4ee4-a293-4144ef2c6142', NULL, NULL, 'Đã phê duyệt và thực thi đồng bộ xóa khỏi đợt IOC-2026-B1.', TIMESTAMPTZ '2026-11-28 16:00:00+07', NULL,
     TIMESTAMPTZ '2026-11-25 09:00:00+07', TIMESTAMPTZ '2026-11-28 16:00:00+07')
ON CONFLICT (id) DO NOTHING;

-- 8 intern_complaint_histories
INSERT INTO intern_complaint_histories (
    id, complaint_id, round_no, event_type, actor_id, actor_role, actor_name,
    from_status, to_status, proposed_action, replacement_user_id, replacement_user_name,
    reason, suggestion, created_at
) VALUES
    ('99000004-0000-4000-8000-000000000001', '99000003-0000-4000-8000-000000000001', 0, 'CREATED', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'HR Account One', NULL, 'PENDING_STAFF_REVIEW', NULL, NULL, NULL, 'HR gửi báo cáo vi phạm sprint tuần 2.', NULL, TIMESTAMPTZ '2026-12-27 14:00:00+07'),
    ('99000004-0000-4000-8000-000000000002', '99000003-0000-4000-8000-000000000001', 1, 'FORWARDED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'Hoàng Thu Hà', 'PENDING_STAFF_REVIEW', 'ASSIGNED_TO_MENTOR', NULL, NULL, NULL, 'Chuyển Mentor xác minh và đề xuất phương án.', NULL, TIMESTAMPTZ '2026-12-28 11:00:00+07'),
    ('99000004-0000-4000-8000-000000000003', '99000003-0000-4000-8000-000000000002', 0, 'CREATED', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'HR Account One', NULL, 'PENDING_STAFF_REVIEW', NULL, NULL, NULL, 'Gửi phản ánh nộp biên bản trễ.', NULL, TIMESTAMPTZ '2026-12-29 16:00:00+07'),
    ('99000004-0000-4000-8000-000000000004', '99000003-0000-4000-8000-000000000003', 0, 'CREATED', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'HR Account One', NULL, 'PENDING_STAFF_REVIEW', NULL, NULL, NULL, 'HR phản ánh tiến độ.', NULL, TIMESTAMPTZ '2026-11-21 15:00:00+07'),
    ('99000004-0000-4000-8000-000000000005', '99000003-0000-4000-8000-000000000003', 0, 'REJECTED', '11543763-075b-4fac-a197-c106523d1b1a', 'STAFF', 'Trần Quang Huy', 'PENDING_STAFF_REVIEW', 'REJECTED_BY_STAFF', NULL, NULL, NULL, 'Chưa đủ căn cứ xử lý kỷ luật.', 'Trao đổi trực tiếp với Mentor.', TIMESTAMPTZ '2026-11-22 10:00:00+07'),
    ('99000004-0000-4000-8000-000000000006', '99000003-0000-4000-8000-000000000004', 0, 'CREATED', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'HR Account One', NULL, 'PENDING_STAFF_REVIEW', NULL, NULL, NULL, 'Vắng mặt không phép 5 buổi liên tiếp.', NULL, TIMESTAMPTZ '2026-11-25 09:00:00+07'),
    ('99000004-0000-4000-8000-000000000007', '99000003-0000-4000-8000-000000000004', 1, 'MENTOR_PROPOSED', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'MENTOR', 'Phạm Minh Đức', 'ASSIGNED_TO_MENTOR', 'PENDING_STAFF_APPROVAL', 'REMOVE_ONLY', NULL, NULL, 'Đề xuất rút khỏi đợt IOC-2026-B1.', NULL, TIMESTAMPTZ '2026-11-27 14:00:00+07'),
    ('99000004-0000-4000-8000-000000000008', '99000003-0000-4000-8000-000000000004', 1, 'EXECUTED', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'Hoàng Thu Hà', 'PENDING_STAFF_APPROVAL', 'EXECUTED', 'REMOVE_ONLY', NULL, NULL, 'Đã thực thi đồng bộ qua Saga sang job-service.', NULL, TIMESTAMPTZ '2026-11-28 16:00:00+07')
ON CONFLICT (id) DO NOTHING;
