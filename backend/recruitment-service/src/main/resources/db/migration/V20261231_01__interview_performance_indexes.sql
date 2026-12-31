-- ==============================================================================
-- V20261231_01__interview_performance_indexes.sql
-- Indexes to speed up interview conflict detection, slot listing, and schedule queries
-- ==============================================================================

CREATE INDEX IF NOT EXISTS idx_interview_rounds_interviewer_email_lower
    ON interview_rounds (LOWER(interviewer_email))
    WHERE interviewer_email IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_interview_slots_round_status_time
    ON interview_slots (round_id, status, start_at, end_at);

CREATE INDEX IF NOT EXISTS idx_interview_schedules_status
    ON interview_schedules (status);
