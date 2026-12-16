-- =============================================================================
-- Drop migrated Assessment, Skill, Badge & Evaluation tables from profile_db
-- (Data is now owned by assessment-service / assessment_db)
-- =============================================================================

DROP TRIGGER IF EXISTS trg_prevent_change_logs_update ON change_logs;
DROP FUNCTION IF EXISTS prevent_change_logs_modification();
DROP TABLE IF EXISTS change_logs CASCADE;

DROP TABLE IF EXISTS evaluation_scores CASCADE;
DROP TABLE IF EXISTS evaluations CASCADE;
DROP TABLE IF EXISTS evaluation_criteria CASCADE;
DROP TABLE IF EXISTS evaluation_templates CASCADE;

DROP TABLE IF EXISTS profile_badges CASCADE;
DROP TABLE IF EXISTS badge_rules CASCADE;

DROP TRIGGER IF EXISTS trg_score_weights_sum ON score_weights;
DROP FUNCTION IF EXISTS check_score_weights_sum();
DROP TABLE IF EXISTS candidate_composite_scores CASCADE;
DROP TABLE IF EXISTS score_adjustments CASCADE;
DROP TABLE IF EXISTS score_weights CASCADE;

DROP TABLE IF EXISTS skill_scores CASCADE;
DROP TABLE IF EXISTS skill_evidences CASCADE;
DROP TABLE IF EXISTS skill_mappings CASCADE;
DROP TABLE IF EXISTS skills CASCADE;

