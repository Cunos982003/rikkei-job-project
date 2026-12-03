-- V20261202_02__add_invited_by_user_id_to_rounds.sql
-- Track which HR user sent/updated the interview round slots so confirmations notify HR

ALTER TABLE interview_rounds
    ADD COLUMN IF NOT EXISTS invited_by_user_id UUID NULL;
