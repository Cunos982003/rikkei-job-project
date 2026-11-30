-- NT-16: Chỉ mục tối ưu hiệu năng tìm kiếm ứng viên và điểm kỹ năng
CREATE INDEX IF NOT EXISTS idx_skill_scores_skill_verified ON skill_scores(skill_id, verified_score);
CREATE INDEX IF NOT EXISTS idx_candidate_profiles_visibility ON candidate_profiles(visibility);
