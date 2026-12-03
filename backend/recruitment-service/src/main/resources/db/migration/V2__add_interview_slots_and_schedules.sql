-- ==============================================================================
-- V2__add_interview_slots_and_schedules.sql: Core recruitment, interviews, offers
-- Matches JPA entities: Recruitment, RecruitmentStatusHistory, InterviewRound,
-- InterviewSlot, InterviewSchedule, Offer, EmploymentRecord (Schema DDL only)
-- ==============================================================================

CREATE TABLE IF NOT EXISTS recruitments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    job_id UUID NOT NULL,
    company_id UUID,
    user_id UUID NOT NULL,
    cv_id UUID,
    cv_snapshot_url VARCHAR(500),
    cover_letter TEXT,
    candidate_email VARCHAR(255),
    status SMALLINT NOT NULL CHECK (status BETWEEN 0 AND 6),
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_recruitments_user ON recruitments(user_id);
CREATE INDEX IF NOT EXISTS idx_recruitments_company ON recruitments(company_id);
CREATE INDEX IF NOT EXISTS idx_recruitments_job ON recruitments(job_id);

CREATE TABLE IF NOT EXISTS recruitment_status_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    recruitment_id UUID NOT NULL,
    from_status SMALLINT NOT NULL CHECK (from_status BETWEEN 0 AND 6),
    to_status SMALLINT NOT NULL CHECK (to_status BETWEEN 0 AND 6),
    actor_id UUID NOT NULL,
    note TEXT,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_recruitment_history_rec ON recruitment_status_history(recruitment_id);

CREATE TABLE IF NOT EXISTS interview_rounds (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    recruitment_id UUID NOT NULL REFERENCES recruitments(id) ON DELETE CASCADE,
    round_no INT NOT NULL DEFAULT 1,
    name VARCHAR(255) NOT NULL,
    interviewer_email VARCHAR(255),
    scheduled_at TIMESTAMP WITHOUT TIME ZONE,
    result VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (result IN ('PENDING', 'PASS', 'FAIL')),
    score INT CHECK (score IS NULL OR (score >= 0 AND score <= 100)),
    note TEXT,
    created_at TIMESTAMP WITHOUT TIME ZONE DEFAULT now(),
    CONSTRAINT uk_interview_rounds_recruitment_round_no UNIQUE (recruitment_id, round_no)
);

ALTER TABLE interview_rounds ADD COLUMN IF NOT EXISTS interviewer_email VARCHAR(255);
ALTER TABLE interview_rounds ADD COLUMN IF NOT EXISTS result VARCHAR(20) NOT NULL DEFAULT 'PENDING';
ALTER TABLE interview_rounds ADD COLUMN IF NOT EXISTS score INT;
ALTER TABLE interview_rounds ADD COLUMN IF NOT EXISTS note TEXT;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uk_interview_rounds_recruitment_round_no'
    ) THEN
        ALTER TABLE interview_rounds
            ADD CONSTRAINT uk_interview_rounds_recruitment_round_no UNIQUE (recruitment_id, round_no);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_interview_rounds_recruitment ON interview_rounds(recruitment_id);

CREATE TABLE IF NOT EXISTS interview_slots (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    round_id UUID NOT NULL REFERENCES interview_rounds(id) ON DELETE CASCADE,
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'PICKED', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_interview_slots_round ON interview_slots(round_id);

CREATE TABLE IF NOT EXISTS interview_schedules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    round_id UUID NOT NULL REFERENCES interview_rounds(id) ON DELETE CASCADE,
    slot_id UUID NOT NULL REFERENCES interview_slots(id) ON DELETE CASCADE,
    meet_url VARCHAR(500) NOT NULL,
    reminded_24h_at TIMESTAMPTZ,
    reminded_1h_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'DONE', 'CANCELLED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_interview_schedules_round ON interview_schedules(round_id);
CREATE INDEX IF NOT EXISTS idx_interview_schedules_slot ON interview_schedules(slot_id);

CREATE TABLE IF NOT EXISTS offers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id UUID NOT NULL UNIQUE REFERENCES recruitments(id) ON DELETE CASCADE,
    company_name VARCHAR(255),
    position VARCHAR(255) NOT NULL,
    salary NUMERIC(15,2) NOT NULL CHECK (salary > 0),
    start_date DATE NOT NULL,
    work_location VARCHAR(500) NOT NULL,
    note TEXT,
    response_deadline TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'SENT' CHECK (status IN ('SENT', 'ACCEPTED', 'DECLINED', 'EXPIRED')),
    responded_at TIMESTAMPTZ,
    decline_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS employment_records (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    company_id UUID NOT NULL,
    company_name VARCHAR(255),
    job_id UUID NOT NULL,
    application_id UUID UNIQUE,
    position VARCHAR(255) NOT NULL,
    start_date DATE NOT NULL,
    confirmed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_employment_records_user ON employment_records(user_id);
