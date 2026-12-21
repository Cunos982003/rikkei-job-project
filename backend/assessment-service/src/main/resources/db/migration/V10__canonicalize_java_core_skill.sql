-- =============================================================================
-- Assessment DB V10: Canonicalize JAVA -> JAVA_CORE (Contract 4 / X4-03)
-- =============================================================================

INSERT INTO skills (code, name, "group", active)
VALUES ('JAVA_CORE', 'Java Core', 'BACKEND', TRUE)
ON CONFLICT (code) DO UPDATE SET active = TRUE;

DO $$
DECLARE
    v_java_id UUID;
    v_java_core_id UUID;
BEGIN
    SELECT id INTO v_java_id FROM skills WHERE code = 'JAVA' LIMIT 1;
    SELECT id INTO v_java_core_id FROM skills WHERE code = 'JAVA_CORE' LIMIT 1;

    IF v_java_id IS NOT NULL AND v_java_core_id IS NOT NULL AND v_java_id <> v_java_core_id THEN
        -- skill_mappings: drop duplicates before repointing
        DELETE FROM skill_mappings sm
        WHERE sm.skill_id = v_java_id
          AND EXISTS (
              SELECT 1 FROM skill_mappings sm2
              WHERE sm2.source = sm.source
                AND sm2.source_code = sm.source_code
                AND sm2.skill_id = v_java_core_id
          );
        UPDATE skill_mappings SET skill_id = v_java_core_id WHERE skill_id = v_java_id;

        -- skill_evidences: drop duplicates on UNIQUE (user_id, skill_id, source, source_ref) before repointing
        DELETE FROM skill_evidences se
        WHERE se.skill_id = v_java_id
          AND EXISTS (
              SELECT 1 FROM skill_evidences se2
              WHERE se2.user_id = se.user_id
                AND se2.source = se.source
                AND se2.source_ref = se.source_ref
                AND se2.skill_id = v_java_core_id
          );
        UPDATE skill_evidences SET skill_id = v_java_core_id WHERE skill_id = v_java_id;

        -- skill_scores: keep higher verified_score when both rows exist
        DELETE FROM skill_scores ss
        WHERE ss.skill_id = v_java_id
          AND EXISTS (
              SELECT 1 FROM skill_scores ss2
              WHERE ss2.user_id = ss.user_id
                AND ss2.skill_id = v_java_core_id
          );
        UPDATE skill_scores SET skill_id = v_java_core_id WHERE skill_id = v_java_id;

        -- score_adjustments
        UPDATE score_adjustments SET skill_id = v_java_core_id WHERE skill_id = v_java_id;

        -- badge_rules
        UPDATE badge_rules SET skill_id = v_java_core_id WHERE skill_id = v_java_id;

        -- evaluation_criteria & evaluation_jd_skill_scores
        UPDATE evaluation_criteria SET skill_id = v_java_core_id WHERE skill_id = v_java_id;
        UPDATE evaluation_jd_skill_scores
        SET skill_id = v_java_core_id,
            skill_code = CASE WHEN UPPER(COALESCE(skill_code, '')) = 'JAVA' THEN 'JAVA_CORE' ELSE skill_code END
        WHERE skill_id = v_java_id OR UPPER(COALESCE(skill_code, '')) = 'JAVA';

        -- self_assessment_scores
        DELETE FROM self_assessment_scores sas
        WHERE sas.skill_id = v_java_id
          AND EXISTS (
              SELECT 1 FROM self_assessment_scores sas2
              WHERE sas2.assessment_id = sas.assessment_id
                AND sas2.skill_id = v_java_core_id
          );
        UPDATE self_assessment_scores SET skill_id = v_java_core_id WHERE skill_id = v_java_id;

        -- Remove legacy JAVA skill row once all FKs are migrated
        DELETE FROM skills WHERE id = v_java_id;
    END IF;
END $$;
