-- Add missing columns to interview_rounds table
ALTER TABLE interview_rounds
ADD COLUMN IF NOT EXISTS name VARCHAR(255) NOT NULL DEFAULT 'Phỏng vấn';

ALTER TABLE interview_rounds
ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT now();

ALTER TABLE interview_rounds
ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT now();

-- Update existing rows with default values
UPDATE interview_rounds SET name = 'Phỏng vấn ' || round_no WHERE name IS NULL OR name = 'Phỏng vấn';