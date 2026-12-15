#!/usr/bin/env bash
# =============================================================================
# Migrate Assessment, Skill, Badge & Evaluation data from profile_db -> assessment_db
# Supports running step-by-step so each domain group can be migrated & verified
# independently on VPS.
#
# Usage:
#   export PROFILE_DB_URL="postgresql://user:pass@host:5432/profile_db"
#   export ASSESSMENT_DB_URL="postgresql://user:pass@host:5432/assessment_db"
#
#   bash scripts/migrate-profile-to-assessment-db.sh --step 1       # skills, skill_mappings, skill_evidences, skill_scores
#   bash scripts/migrate-profile-to-assessment-db.sh --step 2       # score_weights, score_adjustments, candidate_composite_scores
#   bash scripts/migrate-profile-to-assessment-db.sh --step 3       # badge_rules, profile_badges
#   bash scripts/migrate-profile-to-assessment-db.sh --step 4       # evaluation_templates, evaluation_criteria, evaluations, evaluation_scores
#   bash scripts/migrate-profile-to-assessment-db.sh --step 5       # change_logs
#   bash scripts/migrate-profile-to-assessment-db.sh --step verify  # verify row counts for all 14 tables
#   bash scripts/migrate-profile-to-assessment-db.sh --step all     # run steps 1..5 + verify (default)
# =============================================================================
set -euo pipefail

PROFILE_DB_URL="${PROFILE_DB_URL:?PROFILE_DB_URL is required}"
ASSESSMENT_DB_URL="${ASSESSMENT_DB_URL:?ASSESSMENT_DB_URL is required}"

STEP="all"
while [[ $# -gt 0 ]]; do
  case "$1" in
    --step)
      STEP="${2:?Missing value for --step}"
      shift 2
      ;;
    *)
      echo "Unknown argument: $1" >&2
      exit 1
      ;;
  esac
done

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

ALL_TABLES=(
  skills
  skill_mappings
  skill_evidences
  skill_scores
  score_weights
  score_adjustments
  candidate_composite_scores
  badge_rules
  profile_badges
  evaluation_templates
  evaluation_criteria
  evaluations
  evaluation_scores
  change_logs
)

migrate_group() {
  local label="$1"
  shift
  local tables=("$@")
  local dump_file="$TMP_DIR/${label}.dump.sql"
  local load_file="$TMP_DIR/${label}.load.sql"

  echo "[$label] Dumping ${tables[*]} from profile_db..."
  local pg_dump_args=(--data-only --column-inserts --on-conflict-do-nothing --no-owner --no-privileges)
  for tbl in "${tables[@]}"; do
    pg_dump_args+=(-t "public.$tbl")
  done
  pg_dump "$PROFILE_DB_URL" "${pg_dump_args[@]}" > "$dump_file"

  {
    echo "BEGIN;"
    if [[ "$label" == "step2-scoring" ]]; then
      echo "ALTER TABLE score_weights DISABLE TRIGGER trg_score_weights_sum;"
      echo "DELETE FROM score_weights;"
    fi
    if [[ "$label" == "step5-audit" ]]; then
      echo "ALTER TABLE change_logs DISABLE TRIGGER trg_prevent_change_logs_update;"
    fi
    cat "$dump_file"
    if [[ "$label" == "step2-scoring" ]]; then
      echo "ALTER TABLE score_weights ENABLE TRIGGER trg_score_weights_sum;"
    fi
    if [[ "$label" == "step5-audit" ]]; then
      echo "ALTER TABLE change_logs ENABLE TRIGGER trg_prevent_change_logs_update;"
    fi
    echo "COMMIT;"
  } > "$load_file"

  echo "[$label] Loading into assessment_db..."
  psql "$ASSESSMENT_DB_URL" -v ON_ERROR_STOP=1 -f "$load_file"
  verify_tables "${tables[@]}"
}

verify_tables() {
  local mismatch=0
  for tbl in "$@"; do
    local src_count dst_count
    src_count="$(psql "$PROFILE_DB_URL" -t -A -c "SELECT COUNT(*) FROM public.$tbl;")"
    dst_count="$(psql "$ASSESSMENT_DB_URL" -t -A -c "SELECT COUNT(*) FROM public.$tbl;")"
    if [[ "$src_count" != "$dst_count" ]]; then
      echo "  WARN/MISMATCH $tbl: profile_db=$src_count vs assessment_db=$dst_count"
      mismatch=1
    else
      echo "  OK $tbl: $dst_count rows"
    fi
  done
  return "$mismatch"
}

case "$STEP" in
  1|skills)
    migrate_group "step1-skills" skills skill_mappings skill_evidences skill_scores
    ;;
  2|scoring)
    migrate_group "step2-scoring" score_weights score_adjustments candidate_composite_scores
    ;;
  3|badges)
    migrate_group "step3-badges" badge_rules profile_badges
    ;;
  4|evaluations)
    migrate_group "step4-evaluations" evaluation_templates evaluation_criteria evaluations evaluation_scores
    ;;
  5|audit)
    migrate_group "step5-audit" change_logs
    ;;
  verify)
    echo "[verify] Checking row counts across all tables..."
    verify_tables "${ALL_TABLES[@]}"
    ;;
  all)
    migrate_group "step1-skills" skills skill_mappings skill_evidences skill_scores
    migrate_group "step2-scoring" score_weights score_adjustments candidate_composite_scores
    migrate_group "step3-badges" badge_rules profile_badges
    migrate_group "step4-evaluations" evaluation_templates evaluation_criteria evaluations evaluation_scores
    migrate_group "step5-audit" change_logs
    echo "[verify] Final row count check..."
    verify_tables "${ALL_TABLES[@]}"
    ;;
  *)
    echo "Invalid --step '$STEP'. Use: 1, 2, 3, 4, 5, verify, or all." >&2
    exit 1
    ;;
esac

echo "Done ($STEP)."
