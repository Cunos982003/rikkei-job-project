ALTER TABLE interview_schedules
    ADD COLUMN IF NOT EXISTS admitted_user_ids TEXT NULL,
    ADD COLUMN IF NOT EXISTS recording_active BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS interview_recordings (
    id UUID PRIMARY KEY,
    schedule_id UUID NOT NULL REFERENCES interview_schedules(id) ON DELETE CASCADE,
    version_no INTEGER NOT NULL,
    file_path VARCHAR(500) NOT NULL,
    duration_seconds INTEGER NULL,
    size_bytes BIGINT NULL,
    recorded_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_interview_recordings_schedule_version UNIQUE (schedule_id, version_no)
);

CREATE INDEX IF NOT EXISTS idx_interview_recordings_schedule
    ON interview_recordings (schedule_id, version_no DESC);
