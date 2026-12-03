-- V20261202_01__add_interview_expiration_tracking.sql
-- Support interview slot expiration tracking, optional response deadline, and 3-strike auto-reject

ALTER TABLE recruitments
    ADD COLUMN IF NOT EXISTS interview_expired_count INT NOT NULL DEFAULT 0;

ALTER TABLE interview_rounds
    ADD COLUMN IF NOT EXISTS slots_response_deadline TIMESTAMPTZ NULL;

ALTER TABLE interview_rounds
    ADD COLUMN IF NOT EXISTS pending_invitation BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE interview_rounds r
SET pending_invitation = TRUE
WHERE r.pending_invitation = FALSE
  AND EXISTS (
      SELECT 1 FROM interview_slots sl
      WHERE sl.round_id = r.id AND sl.status = 'OPEN'
  )
  AND NOT EXISTS (
      SELECT 1 FROM interview_schedules sch
      WHERE sch.round_id = r.id AND sch.status IN ('SCHEDULED', 'DONE')
  );

DO $$
DECLARE
    con_rec RECORD;
BEGIN
    FOR con_rec IN
        SELECT con.conname
        FROM pg_constraint con
        JOIN pg_class rel ON rel.oid = con.conrelid
        JOIN pg_namespace nsp ON nsp.oid = rel.relnamespace
        WHERE nsp.nspname = 'public'
          AND rel.relname = 'interview_slots'
          AND con.contype = 'c'
          AND pg_get_constraintdef(con.oid) ILIKE '%status%'
    LOOP
        EXECUTE format('ALTER TABLE interview_slots DROP CONSTRAINT IF EXISTS %I', con_rec.conname);
    END LOOP;
END $$;

ALTER TABLE interview_slots
    ADD CONSTRAINT chk_interview_slots_status
        CHECK (status IN ('OPEN', 'PICKED', 'CANCELLED', 'EXPIRED'));
