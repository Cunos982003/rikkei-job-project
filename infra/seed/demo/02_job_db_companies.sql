-- =============================================================================
-- DEMO SEED 02: job_db — companies (6 công ty: 5 ACTIVE + 1 LOCKED)
-- Data-only. Logo trỏ local Docker volume /uploads/logos/logo_comp_X.png
-- =============================================================================

INSERT INTO companies (
    id, name, tax_code, industry, size, address, city, website, logo_url,
    description, status, created_by, created_at, updated_at
) VALUES
    ('11111111-1111-4111-8111-111111111111', 'Công ty Cổ phần Rikkeisoft', '0105982765', 'Công nghệ thông tin & Phần mềm', '1000+', 'Tầng 21, Tòa nhà Handico, Phạm Hùng, Nam Từ Liêm', 'Hà Nội', 'https://rikkeisoft.com', '/uploads/logos/logo_comp_1.png', 'Tập đoàn công nghệ hàng đầu Việt Nam chuyên phát triển phần mềm, chuyển đổi số và AI cho thị trường Nhật Bản & toàn cầu.', 'ACTIVE', 'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-10-01 08:00:00+07', NOW()),
    ('22222222-2222-4222-8222-222222222222', 'Rikkei Digital Solutions', '0108123456', 'Chuyển đổi số & Cloud', '201-1000', 'Tầng 12, Tòa nhà FHome, 16 Lý Thường Kiệt, Hải Châu', 'Đà Nẵng', 'https://rikkeidigital.com', '/uploads/logos/logo_comp_2.png', 'Đơn vị tiên phong tư vấn và triển khai nền tảng chuyển đổi số, Cloud Native và Data Analytics.', 'ACTIVE', 'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-10-02 08:00:00+07', NOW()),
    ('33333333-3333-4333-8333-333333333333', 'FPT Software Enterprise', '0101248141', 'Phát triển Phần mềm & Xuất khẩu', '1000+', 'Tòa nhà FPT, 17 Duy Tân, Cầu Giấy', 'Hà Nội', 'https://fptsoftware.com', '/uploads/logos/logo_comp_3.png', 'Doanh nghiệp phần mềm toàn cầu cung cấp dịch vụ kỹ thuật số, Automotive, Cloud và AI.', 'ACTIVE', 'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-10-03 08:00:00+07', NOW()),
    ('44444444-4444-4444-8444-444444444444', 'Viettel Solutions Technology', '0100109106', 'Viễn thông & Hạ tầng số', '1000+', 'Số 1 Trần Hữu Dực, Mỹ Đình 2, Nam Từ Liêm', 'Hà Nội', 'https://solutions.viettel.vn', '/uploads/logos/logo_comp_4.png', 'Tổng công ty Giải pháp Doanh nghiệp triển khai Smart City, Cloud Computing và An ninh mạng.', 'ACTIVE', 'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-10-04 08:00:00+07', NOW()),
    ('55555555-5555-4555-8555-555555555555', 'VNG Cloud & Digital Hub', '0303490096', 'Internet, Fintech & Cloud', '1000+', 'Z06 Đường số 13, Tân Thuận Đông, Quận 7', 'TP. Hồ Chí Minh', 'https://vng.com.vn', '/uploads/logos/logo_comp_5.png', 'Hệ sinh thái công nghệ số hàng đầu với các sản phẩm nền tảng Fintech và Cloud quy mô hàng chục triệu người dùng.', 'ACTIVE', 'staff1@rikkeijobs.test', TIMESTAMPTZ '2026-10-05 08:00:00+07', NOW()),
    ('66666666-6666-4666-8666-666666666666', 'CMC Global Innovation', '0107725034', 'Dịch vụ CNTT & Outsourcing', '1000+', 'Tầng 15, CMC Tower, 11 Duy Tân, Cầu Giấy', 'Hà Nội', 'https://cmcglobal.com.vn', '/uploads/logos/logo_comp_6.png', 'Công ty tạm khóa để phục vụ trình diễn nghiệp vụ kiểm soát doanh nghiệp vi phạm.', 'LOCKED', 'staff2@rikkeijobs.test', TIMESTAMPTZ '2026-10-06 08:00:00+07', NOW())
ON CONFLICT (id) DO UPDATE SET
    name = EXCLUDED.name,
    industry = EXCLUDED.industry,
    size = EXCLUDED.size,
    logo_url = EXCLUDED.logo_url,
    description = EXCLUDED.description,
    status = EXCLUDED.status,
    updated_at = NOW();
