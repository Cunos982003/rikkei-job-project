-- NT-16: Chỉ mục tối ưu hiệu năng tìm kiếm ứng viên theo JD
CREATE INDEX IF NOT EXISTS idx_match_scores_job_score_desc ON match_scores(job_id, score DESC);
CREATE INDEX IF NOT EXISTS idx_job_skills_job_id ON job_skills(job_id);
