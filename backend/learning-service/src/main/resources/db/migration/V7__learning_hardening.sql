-- ==============================================================================
-- V7__learning_hardening.sql: LEARN-02 & LEARN-06 hardening
--   1. Archive duplicate ACTIVE learning paths before enforcing partial unique index
--   2. Partial unique index ensuring at most 1 ACTIVE learning_path per user
--   3. Index gap_results(user_id, target_id) for target-scoped cleanup & reporting
-- ==============================================================================

WITH ranked_active AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY created_at DESC, id DESC) AS rn
    FROM learning_paths
    WHERE status = 'ACTIVE'
)
UPDATE learning_paths lp
SET status = 'ARCHIVED'
FROM ranked_active ra
WHERE lp.id = ra.id
  AND ra.rn > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uq_learning_paths_user_active
    ON learning_paths (user_id)
    WHERE status = 'ACTIVE';

CREATE INDEX IF NOT EXISTS idx_gap_results_user_target
    ON gap_results (user_id, target_id);
