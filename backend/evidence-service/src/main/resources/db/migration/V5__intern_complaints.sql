-- V5: Governed HR Intern Violation Complaint Workflow (HR -> Staff -> Mentor <-> Staff -> Execution)

CREATE TABLE IF NOT EXISTS intern_complaints (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version BIGINT NOT NULL DEFAULT 0,

    job_id UUID NOT NULL,
    job_title VARCHAR(255) NOT NULL,
    company_id UUID NOT NULL,
    company_name VARCHAR(255) NOT NULL,
    ioc_batch_id VARCHAR(64) NOT NULL,
    ioc_batch_name VARCHAR(255),

    hr_user_id UUID NOT NULL,
    hr_name VARCHAR(255),
    violating_user_id UUID NOT NULL,
    violating_user_name VARCHAR(255),
    violating_user_email VARCHAR(255),
    mentor_id UUID NOT NULL,
    mentor_name VARCHAR(255),
    mentor_email VARCHAR(255),

    violation_type VARCHAR(64) NOT NULL,
    confirmed_violation_type VARCHAR(64),
    title VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,
    evidence_note TEXT,

    status VARCHAR(40) NOT NULL DEFAULT 'PENDING_STAFF_REVIEW',
    revision_round INT NOT NULL DEFAULT 0,

    staff_reviewer_id UUID,
    staff_review_note TEXT,
    staff_reviewed_at TIMESTAMPTZ,

    proposed_action VARCHAR(40),
    mentor_resolution_note TEXT,
    replacement_user_id UUID,
    replacement_user_name VARCHAR(255),
    replacement_user_email VARCHAR(255),
    mentor_responded_at TIMESTAMPTZ,

    staff_approver_id UUID,
    staff_rejection_reason TEXT,
    staff_suggestion TEXT,
    staff_approval_note TEXT,
    executed_at TIMESTAMPTZ,
    execution_error TEXT,

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_intern_complaints_violation_type CHECK (
        violation_type IN ('POLICY_VIOLATION', 'SERIOUS_VIOLATION', 'ETHICS_VIOLATION')
    ),
    CONSTRAINT chk_intern_complaints_confirmed_violation CHECK (
        confirmed_violation_type IS NULL OR confirmed_violation_type IN ('POLICY_VIOLATION', 'SERIOUS_VIOLATION', 'ETHICS_VIOLATION')
    ),
    CONSTRAINT chk_intern_complaints_status CHECK (status IN (
        'PENDING_STAFF_REVIEW',
        'REJECTED_BY_STAFF',
        'ASSIGNED_TO_MENTOR',
        'PENDING_STAFF_APPROVAL',
        'REVISION_REQUIRED',
        'EXECUTION_FAILED',
        'EXECUTED',
        'CANCELLED'
    )),
    CONSTRAINT chk_intern_complaints_action CHECK (
        proposed_action IS NULL OR proposed_action IN ('REMOVE_ONLY', 'REMOVE_AND_REPLACE', 'KEEP_INTERN')
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_intern_complaints_open_target
    ON intern_complaints (job_id, violating_user_id)
    WHERE status NOT IN ('EXECUTED', 'REJECTED_BY_STAFF', 'CANCELLED');

CREATE INDEX IF NOT EXISTS idx_intern_complaints_company ON intern_complaints (company_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_intern_complaints_mentor ON intern_complaints (mentor_id, status, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_intern_complaints_status ON intern_complaints (status, updated_at DESC);

CREATE TABLE IF NOT EXISTS intern_complaint_histories (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id UUID NOT NULL REFERENCES intern_complaints(id) ON DELETE CASCADE,
    round_no INT NOT NULL DEFAULT 0,
    event_type VARCHAR(50) NOT NULL,
    actor_id UUID,
    actor_role VARCHAR(32) NOT NULL,
    actor_name VARCHAR(255),
    from_status VARCHAR(40),
    to_status VARCHAR(40) NOT NULL,
    proposed_action VARCHAR(40),
    replacement_user_id UUID,
    replacement_user_name VARCHAR(255),
    reason TEXT,
    suggestion TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_intern_complaint_histories_cid
    ON intern_complaint_histories (complaint_id, created_at ASC);
