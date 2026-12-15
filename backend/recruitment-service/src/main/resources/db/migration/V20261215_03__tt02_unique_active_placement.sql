CREATE UNIQUE INDEX IF NOT EXISTS uk_internship_placements_active_job_user
    ON internship_placements (job_id, user_id)
    WHERE status = 'PLACED';
