-- V20261217_01: Staff-managed IOC Internship Batches with start/end dates

CREATE TABLE IF NOT EXISTS internship_batches (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    batch_code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    description TEXT,
    created_by UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_internship_batches_dates CHECK (end_date >= start_date),
    CONSTRAINT chk_internship_batches_status CHECK (status IN ('OPEN', 'IN_PROGRESS', 'CLOSED'))
);

CREATE INDEX IF NOT EXISTS idx_internship_batches_status_dates
    ON internship_batches (status, start_date DESC);

INSERT INTO internship_batches (batch_code, name, start_date, end_date, status, description)
VALUES
    ('IOC-2026-B1', 'Đợt thực tập IOC Mùa Thu 2026', DATE '2026-09-15', DATE '2026-12-07', 'IN_PROGRESS', 'Đợt thực tập dự án IOC học kỳ mùa Thu 2026'),
    ('IOC-2026-B2', 'Đợt thực tập IOC Mùa Đông 2026', DATE '2026-12-15', DATE '2027-03-08', 'OPEN', 'Đợt thực tập dự án IOC học kỳ mùa Đông 2026')
ON CONFLICT (batch_code) DO NOTHING;
