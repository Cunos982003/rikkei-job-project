-- Tăng giới hạn token mặc định cho AI chat để tránh cắt cụt câu trả lời dài hoặc dùng model có thinking.
UPDATE ai_config
SET max_tokens = 4096
WHERE max_tokens <= 1024;
