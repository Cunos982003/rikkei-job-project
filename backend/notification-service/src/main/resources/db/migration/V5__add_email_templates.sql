-- ==============================================================================
-- V5__add_email_templates.sql: Bảng template email hệ thống (Email Templates)
-- AD-03: Admin quản lý template email (mời phỏng vấn, nhắc lịch, gửi Offer, reset mật khẩu)
-- ==============================================================================

CREATE TABLE IF NOT EXISTS email_templates (
    code VARCHAR(50) PRIMARY KEY,
    subject VARCHAR(255) NOT NULL,
    body TEXT NOT NULL,
    variables JSONB NOT NULL DEFAULT '[]',
    default_subject VARCHAR(255) NOT NULL,
    default_body TEXT NOT NULL,
    updated_by UUID,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_email_templates_updated_at ON email_templates(updated_at DESC);

COMMENT ON TABLE email_templates IS 'Email templates manageable by admin';
COMMENT ON COLUMN email_templates.code IS 'Template code: INTERVIEW_INVITATION, SCHEDULE_REMINDER, OFFER_SENT, PASSWORD_RESET';
COMMENT ON COLUMN email_templates.variables IS 'JSON array of valid variable names e.g. ["candidateName", "jobTitle"]';

-- Seed 4 default templates
INSERT INTO email_templates (code, subject, body, variables, default_subject, default_body, updated_at) VALUES
('INTERVIEW_INVITATION',
 'Mời phỏng vấn: {{jobTitle}} tại {{companyName}}',
 '<p>Kính gửi {{candidateName}},</p><p>Chúng tôi mời bạn tham gia phỏng vấn vị trí <strong>{{jobTitle}}</strong> tại <strong>{{companyName}}</strong>.</p><p>Thời gian: {{interviewTime}}</p><p>Địa điểm/Link: {{interviewLocation}}</p><p>Trân trọng,<br/>Đội ngũ tuyển dụng</p>',
 '["candidateName", "jobTitle", "companyName", "interviewTime", "interviewLocation"]',
 'Mời phỏng vấn: {{jobTitle}} tại {{companyName}}',
 '<p>Kính gửi {{candidateName}},</p><p>Chúng tôi mời bạn tham gia phỏng vấn vị trí <strong>{{jobTitle}}</strong> tại <strong>{{companyName}}</strong>.</p><p>Thời gian: {{interviewTime}}</p><p>Địa điểm/Link: {{interviewLocation}}</p><p>Trân trọng,<br/>Đội ngũ tuyển dụng</p>',
 now()),

('SCHEDULE_REMINDER',
 'Nhắc lịch phỏng vấn: {{jobTitle}} - {{interviewTime}}',
 '<p>Chào {{candidateName}},</p><p>Đây là email nhắc nhở về buổi phỏng vấn vị trí <strong>{{jobTitle}}</strong>.</p><p>Thời gian: {{interviewTime}}</p><p>Địa điểm/Link: {{interviewLocation}}</p><p>Vui lòng đến trước 10 phút.</p><p>Trân trọng,<br/>Đội ngũ tuyển dụng</p>',
 '["candidateName", "jobTitle", "interviewTime", "interviewLocation"]',
 'Nhắc lịch phỏng vấn: {{jobTitle}} - {{interviewTime}}',
 '<p>Chào {{candidateName}},</p><p>Đây là email nhắc nhở về buổi phỏng vấn vị trí <strong>{{jobTitle}}</strong>.</p><p>Thời gian: {{interviewTime}}</p><p>Địa điểm/Link: {{interviewLocation}}</p><p>Vui lòng đến trước 10 phút.</p><p>Trân trọng,<br/>Đội ngũ tuyển dụng</p>',
 now()),

('OFFER_SENT',
 'Thư mời nhận việc: {{jobTitle}} tại {{companyName}}',
 '<p>Kính gửi {{candidateName}},</p><p>Chúc mừng! Chúng tôi chính thức mời bạn nhận vị trí <strong>{{jobTitle}}</strong> tại <strong>{{companyName}}</strong>.</p><p>Mức lương: {{salary}}</p><p>Ngày bắt đầu: {{startDate}}</p><p>Hạn phản hồi: {{responseDeadline}}</p><p>Trân trọng,<br/>Đội ngũ tuyển dụng</p>',
 '["candidateName", "jobTitle", "companyName", "salary", "startDate", "responseDeadline"]',
 'Thư mời nhận việc: {{jobTitle}} tại {{companyName}}',
 '<p>Kính gửi {{candidateName}},</p><p>Chúc mừng! Chúng tôi chính thức mời bạn nhận vị trí <strong>{{jobTitle}}</strong> tại <strong>{{companyName}}</strong>.</p><p>Mức lương: {{salary}}</p><p>Ngày bắt đầu: {{startDate}}</p><p>Hạn phản hồi: {{responseDeadline}}</p><p>Trân trọng,<br/>Đội ngũ tuyển dụng</p>',
 now()),

('PASSWORD_RESET',
 'Đặt lại mật khẩu tài khoản {{appName}}',
 '<p>Chào {{userName}},</p><p>Bạn đã yêu cầu đặt lại mật khẩu. Nhấn vào liên kết dưới đây để tạo mật khẩu mới:</p><p><a href="{{resetLink}}">Đặt lại mật khẩu</a></p><p>Liên kết có hiệu lực trong {{expiryHours}} giờ.</p><p>Nếu bạn không yêu cầu, hãy bỏ qua email này.</p><p>Trân trọng,<br/>Đội ngũ {{appName}}</p>',
 '["userName", "resetLink", "expiryHours", "appName"]',
 'Đặt lại mật khẩu tài khoản {{appName}}',
 '<p>Chào {{userName}},</p><p>Bạn đã yêu cầu đặt lại mật khẩu. Nhấn vào liên kết dưới đây để tạo mật khẩu mới:</p><p><a href="{{resetLink}}">Đặt lại mật khẩu</a></p><p>Liên kết có hiệu lực trong {{expiryHours}} giờ.</p><p>Nếu bạn không yêu cầu, hãy bỏ qua email này.</p><p>Trân trọng,<br/>Đội ngũ {{appName}}</p>',
 now())
ON CONFLICT (code) DO NOTHING;