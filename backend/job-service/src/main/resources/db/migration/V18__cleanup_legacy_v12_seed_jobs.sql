-- Clean up legacy seed jobs left over from removed V12__nt16_seed_50_jds.sql
DELETE FROM job_skills
WHERE job_id IN (
    SELECT id FROM jobs
    WHERE (title LIKE '% (Đợt 1)'
        OR title LIKE '% (Đợt 2)'
        OR title LIKE '% (Đợt 3)'
        OR title LIKE '% (Đợt 4)'
        OR title LIKE '% (Đợt 5)')
      AND description LIKE 'Mô tả chi tiết công việc cho vị trí %Tham gia các dự án trọng điểm phát triển phần mềm.'
);

DELETE FROM match_scores
WHERE job_id IN (
    SELECT id FROM jobs
    WHERE (title LIKE '% (Đợt 1)'
        OR title LIKE '% (Đợt 2)'
        OR title LIKE '% (Đợt 3)'
        OR title LIKE '% (Đợt 4)'
        OR title LIKE '% (Đợt 5)')
      AND description LIKE 'Mô tả chi tiết công việc cho vị trí %Tham gia các dự án trọng điểm phát triển phần mềm.'
);

DELETE FROM jobs
WHERE (title LIKE '% (Đợt 1)'
    OR title LIKE '% (Đợt 2)'
    OR title LIKE '% (Đợt 3)'
    OR title LIKE '% (Đợt 4)'
    OR title LIKE '% (Đợt 5)')
  AND description LIKE 'Mô tả chi tiết công việc cho vị trí %Tham gia các dự án trọng điểm phát triển phần mềm.';
