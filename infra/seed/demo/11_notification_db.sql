-- =============================================================================
-- DEMO SEED 11: notification_db (30 notifications + 2 system_announcements)
-- Giữ nguyên email_templates từ Flyway/VPS. Data-only.
-- =============================================================================

INSERT INTO notifications (
    id, user_id, recipient_role, type, title, body, action_url, read_at, metadata, idempotency_key, created_at
) VALUES
    -- ADMIN (4)
    ('91000001-0000-4000-8000-000000000001', '7f07e166-c18f-41c0-9e4c-083c62812272', 'ADMIN', 'AI_ALERT', 'Cảnh báo Prompt Injection bị chặn', 'Phát hiện 1 yêu cầu chat có dấu hiệu Prompt Injection đã bị hệ thống chặn an toàn.', '/admin/ai-logs', NULL, '{"severity":"MEDIUM"}', 'demo-noti-001', TIMESTAMPTZ '2026-12-30 16:40:05+07'),
    ('91000001-0000-4000-8000-000000000002', '7f07e166-c18f-41c0-9e4c-083c62812272', 'ADMIN', 'ACCOUNT_SECURITY', 'Doanh nghiệp CMC Global Innovation đã bị tạm khóa', 'Staff Hoàng Thu Hà đã khóa công ty do báo cáo vi phạm chưa giải trình.', '/staff/companies', NULL, NULL, 'demo-noti-002', TIMESTAMPTZ '2026-12-19 10:05:00+07'),
    ('91000001-0000-4000-8000-000000000003', '7f07e166-c18f-41c0-9e4c-083c62812272', 'ADMIN', 'LMS_SYNC', 'Đồng bộ dữ liệu LMS / EXAM / PM thành công', 'Đã đồng bộ 10 hồ sơ LMS, 10 kết quả Khảo thí và 6 đợt thực tập PM.', '/staff/sync', TIMESTAMPTZ '2026-12-30 08:00:00+07', NULL, 'demo-noti-003', TIMESTAMPTZ '2026-12-30 07:30:00+07'),
    ('91000001-0000-4000-8000-000000000004', '7f07e166-c18f-41c0-9e4c-083c62812272', 'ADMIN', 'EVIDENCE_REPORT', 'Báo sai bằng chứng mới chờ xử lý', 'Ứng viên Nguyễn Văn An báo sai điểm thi khảo thí SQL (EXAM-DB-2026).', '/admin/overrides', NULL, NULL, 'demo-noti-004', TIMESTAMPTZ '2026-12-29 10:05:00+07'),
    -- STAFF (6)
    ('91000001-0000-4000-8000-000000000005', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'PROFILE_SUBMITTED', 'Hồ sơ chờ duyệt công khai', 'Ứng viên Hoàng Văn Hải (JV-2026-02) vừa gửi yêu cầu công khai hồ sơ.', '/staff/candidates', NULL, NULL, 'demo-noti-005', TIMESTAMPTZ '2026-12-28 14:05:00+07'),
    ('91000001-0000-4000-8000-000000000006', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'JOB_SUBMITTED', 'Tin tuyển dụng mới chờ duyệt', 'Rikkeisoft gửi duyệt tin Backend Cloud Native Developer.', '/staff/jobs', NULL, NULL, 'demo-noti-006', TIMESTAMPTZ '2026-12-29 10:05:00+07'),
    ('91000001-0000-4000-8000-000000000007', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'JOB_SUBMITTED', 'Tin tuyển dụng AI Engineer chờ duyệt', 'FPT Software Enterprise gửi duyệt tin AI Engineer Junior.', '/staff/jobs', NULL, NULL, 'demo-noti-007', TIMESTAMPTZ '2026-12-30 09:05:00+07'),
    ('91000001-0000-4000-8000-000000000008', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'INTERN_COMPLAINT', 'Khiếu nại thực tập sinh mới chờ tiếp nhận', 'HR Rikkeisoft gửi phản ánh nộp biên bản trễ hạn (mẫu chờ duyệt).', '/staff/intern-complaints', NULL, NULL, 'demo-noti-008', TIMESTAMPTZ '2026-12-29 16:05:00+07'),
    ('91000001-0000-4000-8000-000000000009', 'febb9201-6c38-4ee4-a293-4144ef2c6142', 'STAFF', 'INTERNAL_PROPOSAL', 'HR phản hồi đề xuất Private JD', 'HR Account One đề nghị nâng ngưỡng Docker lên 60 điểm cho IOC Xuân 2027.', '/staff/internal-proposals', TIMESTAMPTZ '2026-12-24 14:30:00+07', NULL, 'demo-noti-009', TIMESTAMPTZ '2026-12-22 10:20:00+07'),
    ('91000001-0000-4000-8000-000000000010', '11543763-075b-4fac-a197-c106523d1b1a', 'STAFF', 'VIOLATION_REPORT', 'Báo cáo vi phạm tin tuyển dụng mới', 'Phát sinh báo cáo về mức phụ cấp của tin Mobile React Native Developer.', '/staff/jobs/d0000000-0000-4000-8000-000000000007', NULL, NULL, 'demo-noti-010', TIMESTAMPTZ '2026-12-28 16:05:00+07'),
    -- MENTOR (5)
    ('91000001-0000-4000-8000-000000000011', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'MENTOR', 'INTERN_COMPLAINT', 'Khiếu nại thực tập sinh cần xác minh', 'Staff Hoàng Thu Hà chuyển khiếu nại liên quan Đỗ Thị Hương (IOC-2026-B2).', '/mentor/intern-complaints', NULL, NULL, 'demo-noti-011', TIMESTAMPTZ '2026-12-28 11:05:00+07'),
    ('91000001-0000-4000-8000-000000000012', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'MENTOR', 'EVIDENCE_REPORT', 'Bằng chứng báo sai cần Mentor xác minh', 'Đề nghị xác minh điểm thi Java Core của Đặng Quốc Khánh.', '/mentor/reports', NULL, NULL, 'demo-noti-012', TIMESTAMPTZ '2026-12-27 10:05:00+07'),
    ('91000001-0000-4000-8000-000000000013', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'MENTOR', 'INTERNAL_PROPOSAL', 'Đề xuất Private JD IOC-2027-B1 có phản hồi mới', 'HR Account One phản hồi yêu cầu kỹ năng Docker cho đề xuất nhóm Cloud Native CI/CD.', '/mentor/internal-proposals', NULL, NULL, 'demo-noti-013', TIMESTAMPTZ '2026-12-30 10:10:00+07'),
    ('91000001-0000-4000-8000-000000000014', '6d92183c-1eff-4ce5-9896-de3d1b9b364c', 'MENTOR', 'MENTOR_EVALUATION_SUBMITTED', 'Nhắc hoàn thành phiếu đánh giá bản nháp', 'Phiếu đánh giá IOC-2026-B1 cho Phạm Thu Dung đang ở trạng thái nháp.', '/mentor/evaluations', TIMESTAMPTZ '2026-12-29 09:00:00+07', NULL, 'demo-noti-014', TIMESTAMPTZ '2026-12-28 15:00:00+07'),
    ('91000001-0000-4000-8000-000000000015', '3670bafc-9fef-40b2-a8b2-9cbab0804253', 'MENTOR', 'INTERNAL_PROPOSAL', 'Đề xuất IOC SecOps bị từ chối', 'Viettel Solutions chưa có định biên tiếp nhận thực tập sinh SecOps quý này.', '/mentor/internal-proposals', TIMESTAMPTZ '2026-12-15 09:00:00+07', NULL, 'demo-noti-015', TIMESTAMPTZ '2026-12-14 16:05:00+07'),
    -- HR (9)
    ('91000001-0000-4000-8000-000000000016', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'INTERVIEW_SCHEDULED', 'Lịch phỏng vấn WebRTC ngày 04/01/2027 đã chốt', 'Ứng viên Trần Thị Bình đã xác nhận khung giờ 10:00–11:00 ngày 04/01/2027.', '/hr/interviews', NULL, NULL, 'demo-noti-016', TIMESTAMPTZ '2026-12-30 10:05:00+07'),
    ('91000001-0000-4000-8000-000000000017', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'APPLICATION_SUBMITTED', 'Đơn ứng tuyển mới Java Backend', 'Nguyễn Văn An đã nộp CV vào vị trí Java Backend Developer.', '/hr/applications', TIMESTAMPTZ '2026-12-22 09:00:00+07', NULL, 'demo-noti-017', TIMESTAMPTZ '2026-12-21 09:05:00+07'),
    ('91000001-0000-4000-8000-000000000018', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'OFFER_STATUS_CHANGED', 'Ứng viên chấp nhận Offer!', 'Vũ Đức Giang đã đồng ý nhận việc vị trí React Frontend Developer.', '/hr/applications/77010000-0000-4000-8000-000000000004', TIMESTAMPTZ '2026-12-27 08:30:00+07', NULL, 'demo-noti-018', TIMESTAMPTZ '2026-12-26 16:05:00+07'),
    ('91000001-0000-4000-8000-000000000019', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'INTERN_COMPLAINT', 'Khiếu nại IOC B2 đã chuyển Mentor', 'Khiếu nại về Đỗ Thị Hương đang được Mentor Phạm Minh Đức xử lý.', '/hr/intern-complaints', NULL, NULL, 'demo-noti-019', TIMESTAMPTZ '2026-12-28 11:10:00+07'),
    ('91000001-0000-4000-8000-000000000020', 'f4c530f6-3b46-4e5d-b4db-ce699cd3db25', 'HR', 'JOB_REVIEWED', 'JD Java Backend đã được duyệt', 'Tin tuyển dụng Java Backend Developer đã hiển thị công khai.', '/hr/jobs', TIMESTAMPTZ '2026-12-01 10:00:00+07', NULL, 'demo-noti-020', TIMESTAMPTZ '2026-12-01 09:05:00+07'),
    ('91000001-0000-4000-8000-000000000021', '5326dd94-3eef-481a-ab1c-1067d9697875', 'HR', 'APPLICATION_SUBMITTED', 'Ứng viên mới vào JD Fullstack của bạn', 'Đặng Quốc Khánh đã ứng tuyển vào vị trí Fullstack Engineer (Java + React).', '/hr/applications/77010000-0000-4000-8000-000000000005', NULL, NULL, 'demo-noti-021', TIMESTAMPTZ '2026-12-24 09:05:00+07'),
    ('91000001-0000-4000-8000-000000000022', '5326dd94-3eef-481a-ab1c-1067d9697875', 'HR', 'JOB_REVIEWED', 'JD Fullstack Engineer đã được phê duyệt', 'Tin tuyển dụng do bạn phụ trách đã mở nhận hồ sơ.', '/hr/jobs', TIMESTAMPTZ '2026-12-05 11:00:00+07', NULL, 'demo-noti-022', TIMESTAMPTZ '2026-12-05 10:05:00+07'),
    ('91000001-0000-4000-8000-000000000023', '3a69019f-9dbf-468e-be8c-d59b845ca555', 'HR', 'INTERNAL_PROPOSAL', 'Đề xuất mở Private JD mới từ Staff', 'Hoàng Thu Hà gửi đề xuất nhóm thực tập Data Pipeline IOC Xuân 2027.', '/hr/internal-proposals', NULL, NULL, 'demo-noti-023', TIMESTAMPTZ '2026-12-28 09:05:00+07'),
    ('91000001-0000-4000-8000-000000000024', '3a69019f-9dbf-468e-be8c-d59b845ca555', 'HR', 'APPLICATION_SUBMITTED', 'Đơn ứng tuyển mới DevOps Junior', 'Phạm Thu Dung vừa nộp hồ sơ vào vị trí DevOps Engineer (Junior).', '/hr/applications', NULL, NULL, 'demo-noti-024', TIMESTAMPTZ '2026-12-29 15:05:00+07'),
    -- CANDIDATES (6)
    ('91000001-0000-4000-8000-000000000025', 'ed854c07-f3eb-48f1-a186-4e7135f54645', 'CANDIDATE', 'INTERVIEW_INVITATION', 'Bạn có lời mời phỏng vấn — Hãy chọn khung giờ', 'Rikkeisoft gửi 3 khung giờ phỏng vấn ngày 05–06/01/2027 cho vị trí Java Backend.', '/candidate/interviews', NULL, NULL, 'demo-noti-025', TIMESTAMPTZ '2026-12-29 10:05:00+07'),
    ('91000001-0000-4000-8000-000000000026', '797c5663-386b-4e96-9112-6d3e414b4449', 'CANDIDATE', 'CONTACT_REQUEST_SUBMITTED', 'Yêu cầu mở thông tin liên hệ mới', 'Rikkei Digital Solutions xin phép xem thông tin liên hệ của bạn.', '/candidate/contact-requests', NULL, NULL, 'demo-noti-026', TIMESTAMPTZ '2026-12-29 09:05:00+07'),
    ('91000001-0000-4000-8000-000000000027', '4a09b051-d7ab-40a5-8322-963ec9ebdbd7', 'CANDIDATE', 'OFFER_RECEIVED', 'Chúc mừng! Bạn nhận được thư mời nhận việc (Offer)', 'Rikkeisoft gửi Offer Java Backend (18.000.000 VND), hạn phản hồi 15/01/2027.', '/candidate/offers', NULL, NULL, 'demo-noti-027', TIMESTAMPTZ '2026-12-29 14:05:00+07'),
    ('91000001-0000-4000-8000-000000000028', 'f848319f-9e6e-4815-a697-2fe2400fd32f', 'CANDIDATE', 'JOB_INVITATION', 'Lời mời ứng tuyển mới từ Rikkeisoft', 'Bạn được mời xem xét vị trí Java Backend Developer sau khi hoàn thành học bù.', '/candidate/jobs/d0000000-0000-4000-8000-000000000001', NULL, NULL, 'demo-noti-028', TIMESTAMPTZ '2026-12-27 09:05:00+07'),
    ('91000001-0000-4000-8000-000000000029', '6257a31f-e618-4ec1-ad25-67574b41a04e', 'CANDIDATE', 'APPLICATION_STATUS_CHANGED', 'Chào mừng bạn gia nhập Rikkeisoft!', 'Hồ sơ nhận việc vị trí React Frontend Developer đã được ghi nhận.', '/candidate/offers', TIMESTAMPTZ '2026-12-27 09:00:00+07', NULL, 'demo-noti-029', TIMESTAMPTZ '2026-12-26 16:05:00+07'),
    ('91000001-0000-4000-8000-000000000030', '1c1cae0c-2691-4876-a05e-e1c133a1f013', 'CANDIDATE', 'PROFILE_REVIEWED', 'Hồ sơ cần bổ sung thông tin', 'Hồ sơ bị trả lại với lý do: Thiếu minh chứng dự án thực tế và thông tin học vấn.', '/candidate/profile', NULL, NULL, 'demo-noti-030', TIMESTAMPTZ '2026-12-10 15:05:00+07')
ON CONFLICT (id) DO NOTHING;

-- 2 system_announcements (1 SENT đang hiển thị, 1 DRAFT)
INSERT INTO system_announcements (
    id, title, content, target_roles, created_by, created_at, recipient_count,
    status, sent_at, completed_at, error_message, version
) VALUES
    ('92000001-0000-4000-8000-000000000001', 'Chào mừng Hội đồng Demo Tổng kết Dự án Rikkei Jobs (04/01/2027)',
     'Hệ thống đã sẵn sàng với bộ dữ liệu liên kết xuyên suốt 10 microservice. Chúc buổi trình diễn tổng kết thành công tốt đẹp!',
     'CANDIDATE,HR,MENTOR,STAFF,ADMIN', '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-12-30 08:00:00+07', 21,
     'SENT', TIMESTAMPTZ '2026-12-30 08:01:00+07', TIMESTAMPTZ '2026-12-30 08:01:15+07', NULL, 0),
    ('92000001-0000-4000-8000-000000000002', 'Thông báo mở đăng ký đợt thực tập IOC Mùa Xuân 2027 (Nháp)',
     'Đợt IOC-2027-B1 dự kiến bắt đầu ngày 15/01/2027. Các Mentor và HR có thể bắt đầu gửi đề xuất hợp tác.',
     'MENTOR,HR,STAFF', '7f07e166-c18f-41c0-9e4c-083c62812272', TIMESTAMPTZ '2026-12-30 10:00:00+07', 0,
     'DRAFT', NULL, NULL, NULL, 0)
ON CONFLICT (id) DO NOTHING;
