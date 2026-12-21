-- ==============================================================================
-- V20261221_01__unique_active_interview_schedule.sql
-- Prevents race condition double-booking for interview rounds and slots (REC-02)
-- ==============================================================================

CREATE UNIQUE INDEX IF NOT EXISTS uk_interview_schedules_round_scheduled
    ON interview_schedules (round_id)
    WHERE status = 'SCHEDULED';

CREATE UNIQUE INDEX IF NOT EXISTS uk_interview_schedules_slot_active
    ON interview_schedules (slot_id)
    WHERE status <> 'CANCELLED';
