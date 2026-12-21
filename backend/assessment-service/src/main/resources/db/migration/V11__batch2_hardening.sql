-- =============================================================================
-- Assessment DB V11: Batch 2 Hardening (ASSESS-06, ASSESS-08)
--   1. Optimistic locking version column on evaluations
--   2. Deferrable constraint trigger for score_weights SUM=100 check
-- =============================================================================

ALTER TABLE evaluations
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

DROP TRIGGER IF EXISTS trg_score_weights_sum ON score_weights;
CREATE CONSTRAINT TRIGGER trg_score_weights_sum
    AFTER INSERT OR UPDATE OR DELETE ON score_weights
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION check_score_weights_sum();

