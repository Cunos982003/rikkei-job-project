-- V10: Seed Companies for HR Users
-- Companies referenced by HR users in auth-service seed data

-- Clean up any existing companies with the same IDs or tax_codes to avoid unique constraint violations
DELETE FROM companies WHERE id IN (
    '11111111-1111-4111-8111-111111111111',
    '22222222-2222-4222-8222-222222222222',
    '33333333-3333-4333-8333-333333333333',
    '44444444-4444-4444-8444-444444444444',
    '55555555-5555-4555-8555-555555555555'
) OR tax_code IN (
    '0101234567', '0101234568', '0101234569', '0101234570', '0101234571'
);

INSERT INTO companies (id, name, tax_code, industry, size, address, city, website, logo_url, description, status, created_by, created_at, updated_at)
VALUES
    (
        '11111111-1111-4111-8111-111111111111',
        'Rikkei Education',
        '0101234567',
        'Education & Training',
        '201-1000',
        'Tầng 6, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'Hà Nội',
        'https://rikkei.edu.vn',
        'https://rikkei.edu.vn/logo.png',
        'Đơn vị đào tạo và cung cấp nhân lực IT hàng đầu Việt Nam',
        'ACTIVE',
        'system',
        NOW() - interval '30 days',
        NOW()
    ),
    (
        '22222222-2222-4222-8222-222222222222',
        'Rikkei Technology',
        '0101234568',
        'Information Technology',
        '51-200',
        'Tầng 5, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'Hà Nội',
        'https://rikkei.tech',
        'https://rikkei.tech/logo.png',
        'Công ty phát triển phần mềm và giải pháp công nghệ',
        'ACTIVE',
        'system',
        NOW() - interval '30 days',
        NOW()
    ),
    (
        '33333333-3333-4333-8333-333333333333',
        'Rikkei Solutions',
        '0101234569',
        'Business Consulting',
        '1-50',
        'Tầng 4, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'Hà Nội',
        'https://rikkei.solutions',
        'https://rikkei.solutions/logo.png',
        'Công ty tư vấn và giải pháp doanh nghiệp',
        'ACTIVE',
        'system',
        NOW() - interval '30 days',
        NOW()
    ),
    (
        '44444444-4444-4444-8444-444444444444',
        'Rikkei Digital',
        '0101234570',
        'Digital Marketing',
        '1-50',
        'Tầng 3, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'Hà Nội',
        'https://rikkei.digital',
        'https://rikkei.digital/logo.png',
        'Đại lý marketing số và quảng cáo trực tuyến',
        'ACTIVE',
        'system',
        NOW() - interval '30 days',
        NOW()
    ),
    (
        '55555555-5555-4555-8555-555555555555',
        'Rikkei Academy',
        '0101234571',
        'Education & Training',
        '51-200',
        'Tầng 2, Tòa nhà Rikkei, 333 Nguyễn Trãi, Thanh Xuân',
        'Hà Nội',
        'https://rikkei.academy',
        'https://rikkei.academy/logo.png',
        'Học viện đào tạo kỹ năng số và IT',
        'ACTIVE',
        'system',
        NOW() - interval '30 days',
        NOW()
    )
ON CONFLICT (id) DO UPDATE SET
    name = EXCLUDED.name,
    tax_code = EXCLUDED.tax_code,
    industry = EXCLUDED.industry,
    size = EXCLUDED.size,
    address = EXCLUDED.address,
    city = EXCLUDED.city,
    website = EXCLUDED.website,
    logo_url = EXCLUDED.logo_url,
    description = EXCLUDED.description,
    status = EXCLUDED.status,
    updated_at = NOW();